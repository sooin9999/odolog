import { expect, test, type Page } from '@playwright/test'

import { errorGuard, registerVehicle, signUp, transferLink, uniqueEmail } from './helpers.ts'

const guard = errorGuard()

test.beforeEach(({ page }) => {
  guard.reset()
  guard.watch(page)
})

test.afterEach(async () => {
  await guard.closeAll()
  expect(guard.errors).toEqual([])
})

/** 정비 하나(금액·설명)와 지출 하나. 중고로 넘길 때 무엇이 빠지는지 보려고 */
async function addRecords(page: Page) {
  await page.getByRole('button', { name: '정비 기록하기' }).first().click()
  await page.locator('#type').selectOption('ENGINE_OIL')
  await page.locator('#cost').fill('90000')
  await page.locator('#description').fill('단골 정비소')
  await page.locator('#maintenance-section form button[type="submit"]').click()
  await expect(page.locator('#maintenance-section').getByText('90,000')).toBeVisible()
  await page.getByRole('button', { name: '지출 기록하기' }).first().click()
  await page.locator('#expense-category').selectOption('INSURANCE')
  await page.locator('#expense-amount').fill('600000')
  await page.locator('#expense-section form button[type="submit"]').click()
  await expect(page.locator('#expense-section').getByText('600,000')).toBeVisible()
}

async function requestTransfer(page: Page, purpose: string, email: string) {
  await page.getByRole('radio', { name: new RegExp(purpose) }).check()
  await page.locator('#transfer-email').fill(email)
  await page.getByRole('button', { name: '이전 요청 보내기' }).click()
  await expect(page.getByRole('status').filter({ hasText: email })).toBeVisible()
  await expect(page.getByText('수락 기다림')).toBeVisible()
}

test('중고로 넘기면 산 사람은 정비의 날짜·종류·주행거리만 받고, 판 차는 지난 차량에서 읽기만 된다', async ({ page, browser }) => {
  const buyerEmail = uniqueEmail('buyer')
  await signUp(page, uniqueEmail('seller'), '파는이')
  const soldUrl = await registerVehicle(page, '12가3456', 30000)
  await addRecords(page)

  const buyer = await guard.open(browser)
  await signUp(buyer, buyerEmail, '사는이')
  await requestTransfer(page, '중고로 팔아요', buyerEmail)

  await buyer.goto(await transferLink(buyerEmail))
  await expect(buyer).toHaveURL(/\/vehicle-transfers\/accept$/)
  await expect(buyer.getByText('파는이 님이 판매한 차의 정비 이력을 보냈습니다.')).toBeVisible()
  await buyer.getByRole('button', { name: '수락하기' }).click()
  await expect(buyer).toHaveURL(/\/vehicles\/[A-Za-z0-9]{12}$/)
  expect(buyer.url()).not.toBe(soldUrl)
  const received = buyer.locator('#maintenance-section')
  await expect(received.getByText('30,000km')).toBeVisible()
  await expect(received.getByText('90,000')).toHaveCount(0)
  await expect(received.getByText('단골 정비소')).toHaveCount(0)
  await expect(buyer.locator('#expense-section').getByText('600,000')).toHaveCount(0)

  // 판 사람: 목록에서 빠지고 지난 차량으로. 쓴 돈은 홈 합계에 그대로
  await page.goto('/vehicles')
  await page.getByText('지난 차량 1대').click()
  await expect(page).toHaveURL(/\/vehicles\/archived$/)
  await page.getByText('기아 카니발').click()
  await expect(page).toHaveURL(soldUrl)
  await expect(page.getByText('중고로 넘긴 차입니다. 기록을 보거나 차를 지울 수만 있습니다.')).toBeVisible()
  await expect(page.locator('#maintenance-section').getByText('90,000')).toBeVisible()
  await expect(page.getByRole('button', { name: /수정|기록하기|추가/ })).toHaveCount(0)
  await page.goto('/')
  await expect(page.getByText('690,000').first()).toBeVisible()
})

test('가족에게 넘기면 같은 차가 모든 기록과 함께 가고, 함께 쓰기를 고른 앞 주인은 공유받은 사람으로 남는다', async ({ page, browser }) => {
  const childEmail = uniqueEmail('child')
  await signUp(page, uniqueEmail('parent'), '엄마')
  const url = await registerVehicle(page, '34나5678', 30000)
  await addRecords(page)

  const child = await guard.open(browser)
  await signUp(child, childEmail, '아이')
  await page.getByRole('radio', { name: /가족에게 넘겨요/ }).check()
  // 카드를 연 뒤에 적은 기록도 세는지
  await expect(page.locator('form').filter({ has: page.locator('#transfer-email') }).getByText('1건')).toHaveCount(2)
  await page.getByLabel('넘긴 뒤에도 함께 쓰기').check()
  await requestTransfer(page, '가족에게 넘겨요', childEmail)

  await child.goto(await transferLink(childEmail))
  await child.getByRole('button', { name: '수락하기' }).click()
  await expect(child).toHaveURL(url)
  await expect(child.locator('#maintenance-section').getByText('90,000')).toBeVisible()
  await expect(child.locator('#expense-section').getByText('600,000')).toBeVisible()
  await expect(child.locator('#transfer-email')).toHaveCount(0)
  await expect(child.getByRole('radio', { name: /중고로 팔아요/ })).toBeVisible()

  await page.reload()
  await expect(page.getByText('아이 님이 공유함')).toBeVisible()
  await expect(page.getByRole('radio', { name: /중고로 팔아요/ })).toHaveCount(0)
})
