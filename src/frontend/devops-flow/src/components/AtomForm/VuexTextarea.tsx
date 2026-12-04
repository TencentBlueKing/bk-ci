import { defineComponent } from 'vue'
import { readNativeInputValue } from '@/utils/nativeInputValue'
import { Input } from 'bkui-vue'

export default defineComponent({
  name: 'VuexTextarea',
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
    rows: {
      type: Number,
      default: 3,
    },
  },
  emits: ['change', 'update:value'],
  setup(props, { emit }) {
    const handleChange = (value: string | number) => {
      emit('update:value', value)
      emit('change', value)
      props.handleChange(props.name, value)
    }

    // bkui-vue Input ignores input/change while IME composition is active. If the textarea is
    // blurred mid-composition, the DOM holds the text but the model does not, and the next
    // re-render would wipe it. Commit the native value on blur.
    const handleBlur = (event: FocusEvent) => {
      const nativeValue = readNativeInputValue(event)
      if (nativeValue !== undefined && nativeValue !== String(props.value ?? '')) {
        handleChange(nativeValue)
      }
    }

    return () => (
      <Input
        type="textarea"
        modelValue={props.value}
        name={props.name}
        placeholder={props.placeholder}
        disabled={props.disabled}
        rows={props.rows}
        onChange={handleChange}
        onBlur={handleBlur}
      />
    )
  },
})
