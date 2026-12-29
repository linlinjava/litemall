const { test, expect } = require('@playwright/test')

// 管理后台关键路径冒烟：默认只验证无需凭据的入口路径，
// 配置 E2E_USERNAME / E2E_PASSWORD 后追加登录成功路径（需后端关闭登录验证码）。
test.describe('管理后台冒烟', () => {
  test('登录页渲染账号与密码输入框', async ({ page }) => {
    await page.goto('/#/login')
    await expect(page.locator('input[name="username"]')).toBeVisible()
    await expect(page.locator('input[name="password"]')).toBeVisible()
  })

  test('未登录访问后台首页会跳转到登录页', async ({ page }) => {
    await page.goto('/#/dashboard')
    await expect(page).toHaveURL(/\/login/)
  })

  test('带上凭据后可登录进入后台', async ({ page }) => {
    const username = process.env.E2E_USERNAME
    const password = process.env.E2E_PASSWORD
    test.skip(!username || !password, '未配置 E2E_USERNAME / E2E_PASSWORD，跳过登录路径')

    await page.goto('/#/login')
    await page.locator('input[name="username"]').fill(username)
    await page.locator('input[name="password"]').fill(password)

    const captchaInput = page.locator('input[name="code"]')
    if (await captchaInput.count()) {
      test.skip(true, '登录启用验证码，自动化登录需在部署环境关闭验证码后运行')
    }

    await page.getByRole('button', { name: /登录|Login/ }).click()
    await expect(page).not.toHaveURL(/\/login/)
    await expect(page).toHaveURL(/\/dashboard/)
  })
})
