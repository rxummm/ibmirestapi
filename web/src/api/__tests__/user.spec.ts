import { describe, expect, it, vi } from 'vitest'
import {
  disableMfa,
  enrollMfa,
  fetchUserPreferences,
  saveUserPreferences,
  verifyMfa,
} from '../user'

const http = vi.hoisted(() => ({
  get: vi.fn(),
  put: vi.fn(),
  post: vi.fn(),
}))

vi.mock('../http', () => ({ default: http }))

describe('user api', () => {
  it('GETs /v1/user/preferences silently', async () => {
    http.get.mockResolvedValue({ preferences: { theme: 'dark' } })
    await expect(fetchUserPreferences()).resolves.toEqual({ preferences: { theme: 'dark' } })
    expect(http.get).toHaveBeenCalledWith('/v1/user/preferences', { silent: true })
  })

  it('PUTs the { preferences } envelope', async () => {
    http.put.mockResolvedValue({})
    await saveUserPreferences({ theme: 'dark', locale: 'en-US' })
    expect(http.put).toHaveBeenCalledWith(
      '/v1/user/preferences',
      { preferences: { theme: 'dark', locale: 'en-US' } },
      { silent: true },
    )
  })

  it('calls the MFA endpoints', async () => {
    http.post.mockResolvedValue({})
    await enrollMfa()
    await verifyMfa('123456')
    await disableMfa('654321')

    expect(http.post).toHaveBeenNthCalledWith(1, '/v1/user/mfa/enroll')
    expect(http.post).toHaveBeenNthCalledWith(2, '/v1/user/mfa/verify', { code: '123456' })
    expect(http.post).toHaveBeenNthCalledWith(3, '/v1/user/mfa/disable', { code: '654321' })
  })
})
