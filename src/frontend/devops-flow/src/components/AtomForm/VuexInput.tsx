import { defineComponent } from 'vue'
import { readNativeInputValue } from '@/utils/nativeInputValue'
import { Input } from 'bkui-vue'

export default defineComponent({
  name: 'VuexInput',
  props: {
    value: {
      type: [String, Number],
      default: '',
    },
    name: {
      type: String,
      required: true,
    },
    handleChange: {
      type: Function,
      default: () => () => {},
    },
    disabled: {
      type: Boolean,
      default: false,
    },
    placeholder: {
      type: String,
      default: '',
    },
    type: {
      type: String,
      default: 'text',
    },
  },
  emits: ['change', 'update:value'],
  setup(props, { emit }) {
    const handleInput = (value: string | number) => {
      emit('update:value', value)
      emit('change', value)
      props.handleChange(props.name, value)
    }

    // bkui-vue Input ignores input/change while IME composition is active. If the input is
    // blurred mid-composition, the DOM holds the text but the model does not, and the next
    // re-render would wipe it. Commit the native value on blur.
    const handleBlur = (event: FocusEvent) => {
      const nativeValue = readNativeInputValue(event)
      if (nativeValue !== undefined && nativeValue !== String(props.value ?? '')) {
        handleInput(nativeValue)
        return
      }
      emit('change', props.value)
    }

    return () => (
      <Input
        modelValue={props.value}
        name={props.name}
        type={props.type as any}
        placeholder={props.placeholder}
        disabled={props.disabled}
        onInput={handleInput}
        onBlur={handleBlur}
      />
    )
  },
})
