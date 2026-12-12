use crate::error::Error;
use crate::validation::has_control;
use serde::{Deserialize, Serialize};
use std::{future::Future, pin::Pin};

pub type CaptchaFuture<'a> = Pin<Box<dyn Future<Output = Option<CaptchaSolution>> + Send + 'a>>;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct CaptchaSolution {
    pub lot_number: String,
    pub captcha_output: String,
    pub pass_token: String,
    pub gen_time: String,
}

impl CaptchaSolution {
    pub fn parse(raw: &str) -> Result<Self, Error> {
        if raw.len() > 4096 {
            return Err(Error::InvalidInput("captcha proof is too large"));
        }
        let solution: Self = serde_json::from_str(raw)
            .map_err(|_| Error::InvalidInput("invalid captcha proof"))?;
        solution.validate()?;
        solution.encode()?;
        Ok(solution)
    }

    pub fn encode(&self) -> Result<String, Error> {
        self.validate()?;
        let encoded = serde_json::to_string(self)
            .map_err(|_| Error::InvalidInput("invalid captcha proof"))?;
        if encoded.len() > 4096 {
            return Err(Error::InvalidInput("captcha proof is too large"));
        }
        Ok(encoded)
    }

    fn validate(&self) -> Result<(), Error> {
        for value in [
            &self.lot_number,
            &self.captcha_output,
            &self.pass_token,
            &self.gen_time,
        ] {
            if value.is_empty() || has_control(value) {
                return Err(Error::InvalidInput("invalid captcha proof"));
            }
        }
        Ok(())
    }
}

pub trait CaptchaHandler: Send + Sync {
    fn solve(&self) -> CaptchaFuture<'_>;
}
