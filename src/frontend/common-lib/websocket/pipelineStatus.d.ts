export function loadStatusBatches<T>(
    ids: string[],
    load: (batch: string[]) => Promise<Record<string, T>>,
): Promise<Record<string, T>>

export function beginStatusRequest<T extends object>(rows: T[]): (row: T) => boolean

export function pipelineStatusPatch<T extends object>(
    row: T,
    status: Partial<T> | undefined,
    formatStages: (status: Partial<T>) => unknown,
): Partial<T> | null
