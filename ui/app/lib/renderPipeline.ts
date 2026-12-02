export interface RenderSchedulerOptions {
  delayMs: number
  dispatch: (source: string, seq: number) => void
  setTimeoutFn?: (handler: () => void, ms: number) => unknown
  clearTimeoutFn?: (handle: unknown) => void
}

export interface RenderScheduler {
  readonly latestSeq: number
  schedule: (source: string) => void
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
    schedule(source: string): void {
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
    },
    cancel(): void {
      if (timer !== null) clearTimeoutFn(timer)
      timer = null
      pendingSource = null
    },
  }
}

export class SequenceTracker {
  private appliedSeq = 0

  accept(seq: number): boolean {
    if (seq < this.appliedSeq) return false
    this.appliedSeq = seq
    return true
  }
}
