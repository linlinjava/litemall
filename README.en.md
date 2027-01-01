# litemall

Another lightweight online shopping mall system.

**litemall** consists of a Spring Boot backend, a Vue.js admin dashboard, a WeChat Mini Program for customers, and a Vue.js mobile frontend.

- [Documentation](https://linlinjava.gitbook.io/litemall)
- [Contribution Guide](https://linlinjava.gitbook.io/litemall/contribute)
- [FAQ](https://linlinjava.gitbook.io/litemall/faq)
- [API Documentation](https://linlinjava.gitbook.io/litemall/api)

## Source Code

- [Gitee](https://gitee.com/linlinjava/litemall)
- [GitHub](https://github.com/linlinjava/litemall)

## Project Architecture

![Project Architecture](./doc/pics/readme/project-structure.png)

## Technology Stack

1. Spring Boot
2. Vue.js
3. WeChat Mini Program

![Technology Stack](doc/pics/readme/technology-stack.png)

## Features

### Online Shopping Mall Features

- Home page
- Topic lists and topic details
- Category lists and category details
- Brand lists and brand details
- New arrivals and popular products
- Coupon lists and coupon selection
- Group buying
- Product search
- Product details, reviews, and sharing
- Shopping cart
- Order placement
- Order lists, order details, and after-sales services
- Address management, favorites, browsing history, and feedback
- Customer service

### Admin Dashboard Features

- User management
- Shopping mall management
- Product management
- Marketing and promotion management
- System management
- Configuration management
- Statistical reports

## Quick Start

### 1. Set Up the Development Environment

Install the following tools:

- [MySQL](https://dev.mysql.com/downloads/mysql/)
- [JDK 8 or later](http://www.oracle.com/technetwork/java/javase/overview/index.html)
- [Maven](https://maven.apache.org/download.cgi)
- [Node.js](https://nodejs.org/en/download/)
- [WeChat Developer Tools](https://developers.weixin.qq.com/miniprogram/dev/devtools/download.html)

### 2. Initialize the Database

Import the following SQL files from the `litemall-db/sql` directory in the specified order:

1. `litemall_schema.sql`
2. `litemall_table.sql`
3. `litemall_data.sql`

### 3. Start the Backend Services

Open a terminal and execute the following commands:

```bash
cd litemall
mvn install
mvn clean package
java -Dfile.encoding=UTF-8 -jar litemall-all/target/litemall-all-2.1.0-exec.jar
```

### 4. Start the Admin Dashboard

Open another terminal and execute:

```bash
cd litemall/litemall-admin
npm install
npm run dev
```

Once the development server starts, open your browser and navigate to:

`http://localhost:9527`

The admin dashboard login page will be displayed.

### 5. Start the Mini Program Frontend

> The `renard-wx` mini program module is frozen and no longer maintained or verified; its source code is kept for reference only. Please use `litemall-wx` for the mini program mall.

Follow these steps:

1. Import the `litemall-wx` project into WeChat Developer Tools.
2. In the project settings, enable **"Do not verify valid domain names, web-view (business domain) domains, TLS versions, or HTTPS certificates."**
3. Click **Compile** to preview the application in WeChat Developer Tools.
4. Alternatively, click **Preview** and scan the generated QR code with your phone. Debugging mode must be enabled on your phone.

**Note:**

The steps above provide only the simplest way to run the application. Features such as WeChat login and WeChat Pay require additional configuration by the developer.

For detailed instructions, refer to the [Project Documentation](https://linlinjava.gitbook.io/litemall/project).

### 6. (Frozen, unmaintained) Start the Mobile Web Frontend

> The `litemall-vue` mobile web module is no longer maintained and is excluded from CI builds and dependency updates; its source code is kept for reference only. Use it at your own risk. Please use `litemall-wx` for the mini program mall.

Open another terminal and execute:

```bash
cd litemall/litemall-vue
npm install
npm run dev
```

Once the development server starts, open your browser (Chrome mobile emulation mode is recommended) and navigate to:

`http://localhost:6255`

The mobile shopping mall interface will be displayed.

## Disclaimer

1. This project is intended for learning and practice purposes only.
2. The project is still under development and is not fully complete. The authors are not responsible for any consequences resulting from its use.
3. The source code is licensed under the [MIT License](./LICENSE), while the project documentation is licensed under [Creative Commons Attribution-NoDerivatives 4.0 International (CC BY-ND 4.0)](https://creativecommons.org/licenses/by-nd/4.0/deed.zh).

## Acknowledgements

This project is based on or inspired by the following projects:

### 1. [nideshop-mini-program](https://github.com/tumobi/nideshop-mini-program)

**Project Description:**

An open-source WeChat Mini Program shopping mall application built with Node.js and MySQL.

**How litemall Uses This Project:**

1. The litemall database is based on the database structure of nideshop-mini-program.
2. The `litemall-wx` module was developed based on nideshop-mini-program.

### 2. [vue-element-admin](https://github.com/PanJiaChen/vue-element-admin)

**Project Description:**

An integrated admin dashboard solution built with Vue.js and Element UI.

**How litemall Uses This Project:**

The frontend framework of the `litemall-admin` module was modified and extended from vue-element-admin.

### 3. [mall-admin-web](https://github.com/macrozheng/mall-admin-web)

**Project Description:**

An e-commerce admin dashboard built with Vue.js and Element UI.

**How litemall Uses This Project:**

Some page layouts and styles in the `litemall-admin` module were inspired by this project.

### 4. [biu](https://github.com/CaiBaoHong/biu)

**Project Description:**

An admin dashboard development scaffold built using vue-element-admin and Spring Boot, following a frontend-backend separation architecture.

**How litemall Uses This Project:**

The permission management functionality in litemall was inspired by this project.

### 5. [vant--mobile-mall](https://github.com/qianzhaoy/vant--mobile-mall)

**Project Description:**

A mobile shopping mall application built using the Vant UI component library.

**How litemall Uses This Project:**

The `litemall-vue` module was developed based on vant--mobile-mall.

## Recommended Projects

### 1. [Flutter_Mall](https://github.com/youxinLu/mall)

A Flutter-based open-source online shopping mall application.

### 2. [Taro_Mall](https://github.com/jiechud/taro-mall)

A multi-platform open-source shopping mall application. Its backend is based on litemall, while its frontend is developed using the Taro framework.

## License

[MIT License](https://github.com/linlinjava/litemall/blob/master/LICENSE)

Copyright (c) 2018-present linlinjava