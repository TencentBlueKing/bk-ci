import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { saveFlowModel, type FlowModel } from '@/api/flowModel'
import { useFlowModelStore } from '../flowModel'

vi.mock('vue-i18n', () => ({ useI18n: () => ({ t: (key: string) => key }) }))
vi.mock('@/api/flowModel', () => ({ saveFlowModel: vi.fn() }))
vi.mock('@/api/flowContentList', () => ({ getPluginProperties: vi.fn() }))
vi.mock('@/utils/validation', () => ({ validateFlowSettings: () => [] }))

function modelWithDefault(length: number) {
  const params = [{ id: 'TEXT', defaultValue: 'a'.repeat(length) }]
  return { stages: [{ containers: [{ params }] }] } as FlowModel
}

describe('Flow draft default validation', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('saves exactly 4000 characters in the default MODEL mode', async () => {
    const store = useFlowModelStore()
    store.flowModel = modelWithDefault(4000)
    await store.saveFlow({ projectId: 'test' })
    expect(saveFlowModel).toHaveBeenCalledWith(expect.objectContaining({ storageType: 'MODEL' }))
  })

  it('blocks 4001 characters in MODEL even with a stale YAML dirty flag', async () => {
    const store = useFlowModelStore()
    store.flowModel = modelWithDefault(4001)
    store.yamlDirty = true
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    try {
      await expect(store.saveFlow({ projectId: 'test', storageType: 'MODEL' }))
        .rejects.toThrow('flow.variable.valueTooLong')
      expect(saveFlowModel).not.toHaveBeenCalled()
      expect(store.loading).toBe(false)
    } finally {
      error.mockRestore()
    }
  })

  it('does not validate a stale model when saving YAML', async () => {
    const store = useFlowModelStore()
    store.flowModel = modelWithDefault(4001)
    await store.saveFlow({ projectId: 'test', storageType: 'YAML', yaml: 'name: example' })
    expect(saveFlowModel).toHaveBeenCalledWith(
      expect.objectContaining({ storageType: 'YAML', yaml: 'name: example' }),
    )
  })
})
