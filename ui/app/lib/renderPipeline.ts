// Framework-free render pipeline for the Diagram Preview (test seam of the
// /editor page): debounces edits and stamps every request with a sequence
// number so that out-of-order responses are dropped. No Vue, no CodeMirror,
// no DOM — the timers are injectable.

export interface RenderSchedulerOptions {
  /** Debounce delay in milliseconds (the page uses 300 ms after the last edit). */
  delayMs: number
  /** Called with the newest source and its sequence number once the delay elapsed. */
  dispatch: (source: string, seq: number) => void
  setTimeoutFn?: (handler: () => void, ms: number) => unknown
  clearTimeoutFn?: (handle: unknown) => void
}

export interface RenderScheduler {
  /** Sequence number of the latest scheduled render (0 before the first one). */
  readonly latestSeq: number
  /** (Re)schedules a render of `source`; returns this request's sequence number. */
  schedule: (source: string) => number
  /** Cancels a pending render, e.g. when the page is unmounted. */
  cancel: () => void
}

export function createRenderScheduler(options: RenderSchedulerOptions): RenderScheduler {
  const setTimeoutFn =
    options.setTimeoutFn ?? ((handler: () => void, ms: number) => setTimeout(handler, ms))
  const clearTimeoutFn =
    options.clearTimeoutFn ??
    ((handle: unknown) => clearTimeout(handle as ReturnType<typeof setTimeout>))

  let latestSeq = 0
  let timer: unknown = null
  let pendingSource: string | null = null

  return {
    get latestSeq() {
      return latestSeq
    },
    schedule(source: string): number {
      latestSeq += 1
      const seq = latestSeq
      pendingSource = source
      if (timer !== null) clearTimeoutFn(timer)
      timer = setTimeoutFn(() => {
        timer = null
        const sourceToRender = pendingSource
        pendingSource = null
        if (sourceToRender !== null) options.dispatch(sourceToRender, seq)
      }, options.delayMs)
      return seq
    },
    cancel(): void {
      if (timer !== null) clearTimeoutFn(timer)
      timer = null
      pendingSource = null
    },
  }
}

/**
 * Tracks the newest applied response: `accept(seq)` returns false for any
 * response older than the newest one already applied, so a slow, stale render
 * never replaces a newer preview.
 */
export class SequenceTracker {
  private appliedSeq = 0

  accept(seq: number): boolean {
    if (seq < this.appliedSeq) return false
    this.appliedSeq = seq
    return true
  }

  reset(): void {
    this.appliedSeq = 0
  }
}
