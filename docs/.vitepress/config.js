export default {
    base: '/fishpi-rust-sdk/',
    lang: 'zh-CN',
    title: 'FishPi Android 扩展开发指南',
    description: 'FishPi Android 插件与主题包开发文档',
    themeConfig: {
        outline: {
            level: 'deep',
            label: '本页目录',
        },
        search: {
            provider: 'local',
        },
        nav: [
            { text: '指南', link: '/' },
            { text: '插件开发', link: '/#快速开始' },
            { text: '主题包', link: '/#自定义主题' },
        ],
        sidebar: [
            {
                text: '插件开发',
                items: [
                    { text: '快速开始', link: '/#快速开始' },
                    { text: '文件头与场景', link: '/#文件头与场景' },
                    { text: 'SDK 基础', link: '/#sdk-基础' },
                    {
                        text: '常用接口',
                        link: '/#常用接口',
                        collapsed: false,
                        items: [
                            { text: '账号与资料', link: '/#账号与资料' },
                            { text: '社区', link: '/#社区' },
                            { text: '聊天与私信', link: '/#聊天与私信' },
                            { text: '参数说明', link: '/#参数说明' },
                        ],
                    },
                    { text: '事件与实时监听', link: '/#事件与实时监听' },
                    { text: '工具与菜单', link: '/#工具与菜单' },
                    { text: '原生页面与对话框', link: '/#原生页面与对话框' },
                    { text: '网络存储与限制', link: '/#网络存储与限制' },
                    { text: '积分与外观', link: '/#积分与外观' },
                    { text: '完整示例', link: '/#完整示例' },
                    { text: '插件管理与调试', link: '/#插件管理与调试' },
                    { text: '能力清单', link: '/#能力清单' },
                    { text: '不兼容项', link: '/#不兼容项' },
                ],
            },
            {
                text: '主题包',
                items: [
                    { text: '自定义主题', link: '/#自定义主题' },
                    { text: '主题包结构', link: '/#主题包结构' },
                    { text: 'theme.json 示例', link: '/#theme-json-示例' },
                    {
                        text: '字段说明',
                        link: '/#字段说明',
                        collapsed: false,
                        items: [
                            { text: 'colors', link: '/#colors' },
                            { text: 'radius', link: '/#radius' },
                            { text: 'spacing', link: '/#spacing' },
                            { text: 'border 与 depth', link: '/#border-与-depth' },
                            { text: '预览图', link: '/#预览图' },
                        ],
                    },
                    { text: '制作建议', link: '/#制作建议' },
                ],
            },
        ],
        socialLinks: [
            { icon: 'github', link: 'https://github.com/KwdeTfpv/fishpi-rust-sdk' },
        ],
    },
}
