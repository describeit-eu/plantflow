// Vitest specs for the framework-free render pipeline (the test seam of the
// /editor page's Diagram Preview): debounce + sequence stamping of render
// requests, and stale-response tracking. The timers are injectable, so the
// specs drive them manually and no real time passes.
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SAMPLE_DIAGRAM } from '../app/lib/sampleDiagram'
import { createRenderScheduler, SequenceTracker } from '../app/lib/renderPipeline'

/**
 * A manual timer harness: captures the scheduled handlers instead of running
 * them, records the cleared handles, and lets a spec fire any captured handler
 * — including one that was "cleared" (a stale timer that still fires).
 */
function manualTimers() {
  const handlers = new Map<unknown, () => void>()
  const cleared: unknown[] = []
  let nextHandle = 0
  return {
    setTimeoutFn: (handler: () => void, _ms: number): unknown => {
      const handle = ++nextHandle
      handlers.set(handle, handler)
      return handle
    },
    clearTimeoutFn: (handle: unknown): void => {
      cleared.push(handle)
    },
    fire: (handle: unknown): void => {
      handlers.get(handle)?.()
    },
    cleared,
  }
}

afterEach(() => {
  vi.useRealTimers()
})

describe('createRenderScheduler (debounce + sequence stamping)', () => {
  it('dispatches the source with its sequence number once the delay elapsed — not before', () => {
    const timers = manualTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
      setTimeoutFn: timers.setTimeoutFn,
      clearTimeoutFn: timers.clearTimeoutFn,
    })
    expect(scheduler.latestSeq).toBe(0) // nothing scheduled yet
    scheduler.schedule(':Receive order;')
    expect(scheduler.latestSeq).toBe(1)
    expect(dispatched).toEqual([]) // still inside the debounce delay
    timers.fire(1)
    expect(dispatched).toEqual([[':Receive order;', 1]])
    expect(scheduler.latestSeq).toBe(1)
  })

  it('debounces rapid edits: the older timer is cleared and only the newest source is dispatched, with the newest seq', () => {
    const timers = manualTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
      setTimeoutFn: timers.setTimeoutFn,
      clearTimeoutFn: timers.clearTimeoutFn,
    })
    scheduler.schedule(':first edit;')
    scheduler.schedule(SAMPLE_DIAGRAM) // the sample document is what the page schedules on open
    scheduler.schedule(':third edit;')
    expect(scheduler.latestSeq).toBe(3)
    expect(timers.cleared).toEqual([1, 2]) // both earlier timers were cancelled
    timers.fire(3)
    expect(dispatched).toEqual([[':third edit;', 3]]) // only the latest source, once
  })

  it('a stale timer that still fires after cancel dispatches nothing', () => {
    const timers = manualTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
      setTimeoutFn: timers.setTimeoutFn,
      clearTimeoutFn: timers.clearTimeoutFn,
    })
    scheduler.schedule(':doomed;')
    scheduler.cancel() // e.g. the page is unmounted
    expect(timers.cleared).toEqual([1])
    timers.fire(1) // the clear did not take effect in time — the stale callback still runs
    expect(dispatched).toEqual([])
  })

  it('cancel without a pending render is a no-op, and scheduling works again afterwards', () => {
    const timers = manualTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
      setTimeoutFn: timers.setTimeoutFn,
      clearTimeoutFn: timers.clearTimeoutFn,
    })
    scheduler.cancel()
    expect(timers.cleared).toEqual([]) // no timer to clear
    scheduler.schedule(':after cancel;')
    timers.fire(1)
    expect(dispatched).toEqual([[':after cancel;', 1]])
  })

  it('schedules again after a render fired', () => {
    const timers = manualTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
      setTimeoutFn: timers.setTimeoutFn,
      clearTimeoutFn: timers.clearTimeoutFn,
    })
    scheduler.schedule(':first;')
    timers.fire(1)
    scheduler.schedule(':second;')
    expect(timers.cleared).toEqual([]) // the fired timer needs no clearing
    timers.fire(2)
    expect(dispatched).toEqual([
      [':first;', 1],
      [':second;', 2],
    ])
  })

  it('falls back to the global timers when none are injected', () => {
    vi.useFakeTimers()
    const dispatched: Array<[string, number]> = []
    const scheduler = createRenderScheduler({
      delayMs: 300,
      dispatch: (source, seq) => dispatched.push([source, seq]),
    })
    scheduler.schedule(SAMPLE_DIAGRAM)
    vi.advanceTimersByTime(299)
    expect(dispatched).toEqual([])
    vi.advanceTimersByTime(1)
    expect(dispatched).toEqual([[SAMPLE_DIAGRAM, 1]])
    // cancel through the default clearTimeout as well
    scheduler.schedule(':cancelled;')
    scheduler.cancel()
    vi.advanceTimersByTime(1000)
    expect(dispatched).toEqual([[SAMPLE_DIAGRAM, 1]])
  })
})

describe('SequenceTracker (stale render responses)', () => {
  it('accepts the newest response and rejects any older one', () => {
    const tracker = new SequenceTracker()
    expect(tracker.accept(3)).toBe(true)
    expect(tracker.accept(2)).toBe(false) // older than the newest applied: stale, dropped
    expect(tracker.accept(1)).toBe(false)
    expect(tracker.accept(3)).toBe(true) // equal to the newest is not older: accepted
    expect(tracker.accept(4)).toBe(true)
    expect(tracker.accept(4)).toBe(true)
    expect(tracker.accept(0)).toBe(false)
  })
})
