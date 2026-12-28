import { useState } from 'react'

/** Keeps the values of a form. field('email') returns the value and onChange props of one input. */
export function useForm(initial) {
  const [values, setValues] = useState(initial)
  const set = (name, value) => setValues((current) => ({ ...current, [name]: value }))
  return {
    values,
    set,
    reset: () => setValues(initial),
    field: (name) => ({ name, value: values[name], onChange: (event) => set(name, event.target.value) }),
  }
}
