import { installErrorMonitor, resetErrorMonitorState } from '@/utils/errorMonitor'

describe('errorMonitor', () => {
  let errorSpy

  beforeEach(() => {
    resetErrorMonitorState()
    errorSpy = jest.spyOn(console, 'error').mockImplementation(() => {})
  })

  afterEach(() => {
    errorSpy.mockRestore()
  })

  it('captures vue errors and keeps the previous handler', () => {
    const previous = jest.fn()
    const Vue = { config: { errorHandler: previous } }
    const sendBeacon = jest.fn()
    const originalBeacon = navigator.sendBeacon
    navigator.sendBeacon = sendBeacon

    installErrorMonitor(Vue, { reportUrl: '/api/error-report' })
    Vue.config.errorHandler(new Error('boom'), null, 'render')

    expect(previous).toHaveBeenCalledTimes(1)
    expect(errorSpy).toHaveBeenCalled()
    expect(sendBeacon).toHaveBeenCalledTimes(1)
    expect(sendBeacon.mock.calls[0][0]).toBe('/api/error-report')

    navigator.sendBeacon = originalBeacon
  })

  it('is idempotent until reset', () => {
    const Vue = { config: {} }
    installErrorMonitor(Vue, { reportUrl: '' })
    const firstHandler = Vue.config.errorHandler
    installErrorMonitor(Vue, { reportUrl: '' })
    expect(Vue.config.errorHandler).toBe(firstHandler)

    firstHandler(new Error('silent'), null, 'created')
    expect(errorSpy).toHaveBeenCalledTimes(1)

    resetErrorMonitorState()
    const nextVue = { config: {} }
    installErrorMonitor(nextVue, { reportUrl: '' })
    expect(nextVue.config.errorHandler).not.toBe(firstHandler)
  })

  it('reports window error events through console without throwing', () => {
    installErrorMonitor({ config: {} }, { reportUrl: '' })
    expect(() => {
      window.dispatchEvent(new ErrorEvent('error', { message: 'window failure' }))
    }).not.toThrow()
    expect(errorSpy).toHaveBeenCalled()
    const payload = errorSpy.mock.calls[0][1]
    expect(payload.type).toBe('window')
  })
})
