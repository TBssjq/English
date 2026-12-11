# 第三方组件许可声明

本项目整体按 GNU General Public License v3.0 only（GPL-3.0-only）发布。下列第三方组件保留各自许可证，GPLv3 与这些许可证兼容。

## backdrop

- 位置：`app/src/main/java/com/kyant/backdrop/`
- 版权：Copyright 2025 Kyant
- 许可证：Apache License 2.0
- 许可证全文：`LICENSES/Apache-2.0.txt`
- 说明：该组件以源码方式集成，并为适配本项目构建做过修改。

## llama.cpp

- 位置：`app/src/main/cpp/llama.cpp/`
- 版权：Copyright (c) 2023-2026 The ggml authors
- 许可证：MIT License
- 许可证全文：`LICENSES/llama.cpp-MIT.txt`
- 说明：源码目录内的 vendored 子组件保留各自目录中的版权与许可证文件。

## mochi-compose

- 位置：`app/src/main/java/com/ssjq/english/ui/motion/MochiMotion.kt`、`app/src/main/java/com/ssjq/english/ui/glass/GlassTier.kt`
- 版权：Copyright 2026, mochi-compose contributors
- 许可证：Apache License 2.0
- 许可证全文：`LICENSES/Apache-2.0.txt`
- 说明：动效 token 与 Regular / Thick / Frosted 材质分层参考并改编自 mochi-compose，未整库引入。

## 其它依赖

AndroidX、Jetpack Compose、OkHttp、Gson、Kotlin 等 Maven 依赖按其发布物中的许可证文件授权，主要使用 Apache License 2.0。分发安装包时应一并保留这些依赖附带的许可证与版权声明。
