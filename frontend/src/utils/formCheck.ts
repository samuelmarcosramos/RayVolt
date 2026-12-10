type Field = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement

function fieldName(field: Field) {
  const label = field.labels?.[0]
  const text = label ? Array.from(label.childNodes).find(node => node.nodeType === Node.TEXT_NODE && node.textContent?.trim())?.textContent : null
  return (text ?? field.getAttribute('aria-label') ?? field.name).replace('(optional)', '').trim().toLowerCase()
}

function messageFor(field: Field) {
  const name = fieldName(field)
  const { validity } = field
  const input = field as HTMLInputElement
  if (validity.valueMissing) return field instanceof HTMLSelectElement ? `Choose the ${name}.` : `Fill in the ${name}.`
  if (validity.typeMismatch && input.type === 'email') return 'Enter a valid email.'
  if (validity.tooShort) return `The ${name} needs at least ${input.minLength} characters.`
  if (validity.tooLong) return `The ${name} can have at most ${input.maxLength} characters.`
  if ((validity.rangeUnderflow || validity.rangeOverflow) && input.min && input.max) return `The ${name} must be between ${input.min} and ${input.max}.`
  if (validity.rangeUnderflow) return `The ${name} must be at least ${input.min}.`
  if (validity.rangeOverflow) return `The ${name} must be at most ${input.max}.`
  if (validity.stepMismatch && input.step === '1') return `The ${name} must be a whole number.`
  return `Enter a valid ${name}.`
}

export function formProblem(form: HTMLFormElement): string | null {
  if (form.checkValidity()) return null
  const field = Array.from(form.elements).find((element): element is Field =>
    (element instanceof HTMLInputElement || element instanceof HTMLSelectElement || element instanceof HTMLTextAreaElement)
    && !element.validity.valid)
  if (!field) return null
  field.focus()
  return messageFor(field)
}
