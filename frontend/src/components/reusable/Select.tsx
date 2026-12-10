import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import './Select.css'

export type SelectOption = { value: string; label: string }

type Props = {
  options: SelectOption[]
  value: string
  onChange: (value: string) => void
  label: string
  placeholder?: string
  name?: string
  disabled?: boolean
}

export default function Select({ options, value, onChange, label, placeholder = '', name, disabled = false }: Props) {
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(0)
  const root = useRef<HTMLDivElement>(null)
  const listId = useId()
  const selected = options.find(option => option.value === value)

  useEffect(() => {
    if (!open) return
    const closeOutside = (event: MouseEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', closeOutside)
    return () => document.removeEventListener('mousedown', closeOutside)
  }, [open])

  function show() {
    setActive(Math.max(0, options.findIndex(option => option.value === value)))
    setOpen(true)
  }

  function choose(option: SelectOption) {
    onChange(option.value)
    setOpen(false)
  }

  function onKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    if (event.key === 'Escape' || event.key === 'Tab') {
      setOpen(false)
      return
    }
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      if (!open) return show()
      const step = event.key === 'ArrowDown' ? 1 : -1
      setActive(index => Math.min(options.length - 1, Math.max(0, index + step)))
      return
    }
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      if (open && options[active]) choose(options[active])
      else show()
    }
  }

  return <div className="select" ref={root}>
    {name && <input type="hidden" name={name} value={value} />}
    <button type="button" role="combobox" aria-label={label} aria-haspopup="listbox" aria-expanded={open}
      aria-controls={listId} aria-activedescendant={open ? `${listId}-${active}` : undefined} disabled={disabled}
      className={`select-button${selected ? '' : ' select-placeholder'}`}
      onClick={() => (open ? setOpen(false) : show())} onKeyDown={onKeyDown}>
      {selected?.label ?? placeholder}
    </button>
    {open && <ul role="listbox" id={listId} aria-label={label} className="select-list">
      {options.map((option, index) => <li key={option.value} id={`${listId}-${index}`} role="option"
        aria-selected={option.value === value} className={index === active ? 'select-option-active' : undefined}
        onMouseDown={event => event.preventDefault()} onMouseEnter={() => setActive(index)}
        onClick={event => { event.preventDefault(); choose(option) }}>
        {option.label}
      </li>)}
    </ul>}
  </div>
}
