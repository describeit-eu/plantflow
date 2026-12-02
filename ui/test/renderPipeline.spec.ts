import { afterEach, describe, expect, it, vi } from 'vitest'
import { SAMPLE_DIAGRAM } from '../app/lib/sampleDiagram'
import { createRenderScheduler, SequenceTracker } from '../app/lib/renderPipeline'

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

function schedulerWith(timers: ReturnType<typeof manualTimers>, delayMs = 300) {
  const dispatched: Array<[string, number]> = []
  const scheduler = createRenderScheduler({
    delayMs,
    dispatch: (source, seq) => dispatched.push([source, seq]),
    setTimeoutFn: timers.setTimeoutFn,
    clearTimeoutFn: timers.clearTimeoutFn,
  })
  return { scheduler, dispatched }
}

afterEach(() => {
  vi.useRealTimers()
})

describe('createRenderScheduler (debounce + sequence stamping)', () => {
  it('dispatches the source with its sequence number once the delay elapsed — not before', () => {
    const timers = manualTimers()
    const { scheduler, dispatched } = schedulerWith(timers)
    expect(scheduler.latestSeq).toBe(0) 
    scheduler.schedule(':Receive order;')
    expect(scheduler.latestSeq).toBe(1)
    expect(dispatched).toEqual([]) 
    timers.fire(1)
    expect(dispatched).toEqual([[':Receive order;', 1]])
    expect(scheduler.latestSeq).toBe(1)
  })

  it('debounces rapid edits: the older timer is cleared and only the newest source is dispatched, with the newest seq', () => {
    const timers = manualTimers()
    const { scheduler, dispatched } = schedulerWith(timers)
    scheduler.schedule(':first edit;')
    scheduler.schedule(SAMPLE_DIAGRAM) 
    scheduler.schedule(':third edit;')
    expect(scheduler.latestSeq).toBe(3)
    expect(timers.cleared).toEqual([1, 2]) 
    timers.fire(3)
    expect(dispatched).toEqual([[':third edit;', 3]]) 
  })

  it('a stale timer that still fires after cancel dispatches nothing', () => {
    const timers = manualTimers()
    const { scheduler, dispatched } = schedulerWith(timers)
    scheduler.schedule(':doomed;')
    scheduler.cancel() 
    expect(timers.cleared).toEqual([1])
    timers.fire(1) 
    expect(dispatched).toEqual([])
  })

  it('cancel without a pending render is a no-op, and scheduling works again afterwards', () => {
    const timers = manualTimers()
    const { scheduler, dispatched } = schedulerWith(timers)
    scheduler.cancel()
    expect(timers.cleared).toEqual([]) 
    scheduler.schedule(':after cancel;')
    timers.fire(1)
    expect(dispatched).toEqual([[':after cancel;', 1]])
  })

  it('schedules again after a render fired', () => {
    const timers = manualTimers()
    const { scheduler, dispatched } = schedulerWith(timers)
    scheduler.schedule(':first;')
    timers.fire(1)
    scheduler.schedule(':second;')
    expect(timers.cleared).toEqual([]) 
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
    expect(tracker.accept(2)).toBe(false) 
    expect(tracker.accept(1)).toBe(false)
    expect(tracker.accept(3)).toBe(true) 
    expect(tracker.accept(4)).toBe(true)
    expect(tracker.accept(4)).toBe(true)
    expect(tracker.accept(0)).toBe(false)
  })
})
