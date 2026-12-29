# 管理后台 E2E 冒烟测试

Playwright 编写的最小冒烟集合，验证部署后的管理后台可访问、未登录跳转登录页，以及（可选）登录成功路径。独立于前端主工程依赖，避免 Playwright 进入主 lockfile 拖慢日常安装。

## 本地运行

```bash
# 1. 先在部署形态或开发形态启动管理后台（与后端）
#    开发形态：cd litemall-admin && npm run dev（默认 http://localhost:9527，已代理 /admin 到后端 8080）

# 2. 安装依赖与浏览器
cd litemall-admin/e2e
npm ci
npx playwright install chromium

# 3. 运行冒烟
E2E_BASE_URL=http://localhost:9527 npm test
```

登录成功用例默认跳过；如需覆盖，需部署环境关闭登录图形验证码，并配置账号：

```bash
E2E_USERNAME=admin123 E2E_PASSWORD=<密码> E2E_BASE_URL=http://localhost:9527 npm test
```

## CI 运行

GitHub Actions 提供手动触发工作流 `.github/workflows/e2e.yml`（workflow_dispatch），填入已部署环境的前端地址即可运行；账号口令经仓库 Secrets `E2E_USERNAME` / `E2E_PASSWORD` 注入。
