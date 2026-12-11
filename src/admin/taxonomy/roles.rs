use crate::session::checked;
use crate::{
    Error, IdempotencyKey, Session,
    admin::{AdminPagination, Administration},
    community::size_param,
};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU8;

pub struct Roles<'a>(&'a Session);
scoped!(Administration<'a>, Roles, roles, self.0);

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Role {
    #[serde(rename = "oId")]
    pub id: String,
    pub role_name: String,
    pub role_description: Option<String>,
    pub user_count: u64,
    pub built_in: bool,
    pub removable: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RolePage {
    pub items: Vec<Role>,
    pub can_manage_admin_perms: bool,
    pub pagination: AdminPagination,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreatedRole {
    pub role_name: String,
    pub role_description: Option<String>,
    pub created_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedRole {
    pub role_id: String,
    pub removed: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PermissionRole {
    #[serde(rename = "oId")]
    pub id: String,
    pub role_name: String,
    pub role_description: Option<String>,
    pub is_admin_role: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Permission {
    #[serde(rename = "oId")]
    pub id: String,
    pub permission_category: String,
    pub category_label: String,
    pub permission_label: String,
    pub permission_grant: bool,
    pub admin_only: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PermissionMatrix {
    pub role: PermissionRole,
    pub can_manage_admin_perms: bool,
    pub items: Vec<Permission>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdatedPermissions {
    pub role_id: String,
    pub granted_count: u64,
    pub updated_at: i64,
}

impl Roles<'_> {
    pub async fn list(&self, size: Option<NonZeroU8>) -> Result<RolePage, Error> {
        let mut query = Vec::new();
        if let Some(size) = size {
            if size.get() > 50 {
                return Err(Error::InvalidInput("role list size cannot exceed 50"));
            }
            query.push(size_param(size.get()));
        }
        self.0.api_get(&["admin", "roles"], &query).await
    }

    pub async fn create(
        &self,
        name: &str,
        description: Option<&str>,
        key: &IdempotencyKey,
    ) -> Result<CreatedRole, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct NewRole<'a> {
            role_name: &'a str,
            #[serde(skip_serializing_if = "Option::is_none")]
            role_description: Option<&'a str>,
        }
        if name.is_empty() {
            return Err(Error::InvalidInput("roleName cannot be empty"));
        }
        let body = NewRole {
            role_name: name,
            role_description: description,
        };
        self.0
            .api_write(Method::POST, &["admin", "roles"], key, &body)
            .await
    }

    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedRole, Error> {
        let receipt: RemovedRole = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "roles", id], key)
            .await?;
        checked(
            receipt,
            |r| r.removed && r.role_id == id,
            "unexpected role removal receipt",
        )
    }

    pub async fn permissions(&self, id: &str) -> Result<PermissionMatrix, Error> {
        let matrix: PermissionMatrix = self
            .0
            .api_get(&["admin", "roles", id, "permissions"], &[])
            .await?;
        checked(
            matrix,
            |m| m.role.id == id,
            "unexpected role in permission matrix",
        )
    }

    pub async fn replace_permissions(
        &self,
        id: &str,
        permission_ids: &[&str],
        key: &IdempotencyKey,
    ) -> Result<UpdatedPermissions, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Grants<'a> {
            permission_ids: &'a [&'a str],
        }
        if permission_ids.iter().any(|s| s.is_empty()) {
            return Err(Error::InvalidInput(
                "permission IDs cannot be empty strings",
            ));
        }
        let receipt: UpdatedPermissions = self
            .0
            .api_write(
                Method::PUT,
                &["admin", "roles", id, "permissions"],
                key,
                &Grants { permission_ids },
            )
            .await?;
        checked(
            receipt,
            |r| r.role_id == id,
            "unexpected role in permission update receipt",
        )
    }
}
