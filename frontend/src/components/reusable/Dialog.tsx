import { useEffect, useRef, type ReactNode } from 'react'
import './Dialog.css'

type Props = {
  open: boolean
  title: string
  busy?: boolean
  onClose: () => void
  children: ReactNode
}

export default function Dialog({ open, title, busy = false, onClose, children }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)
  const titleId = `dialog-${title.replace(/\W+/g, '-').toLowerCase()}`

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    if (open && !element.open) {
      element.showModal()
      element.querySelector<HTMLElement>('[data-autofocus]')?.focus()
    } else if (!open && element.open) element.close()
  }, [open])

  return <dialog ref={dialog} className="dialog" aria-labelledby={titleId} onCancel={event => {
    event.preventDefault()
    if (!busy) onClose()
  }}>
    <h2 id={titleId}>{title}</h2>
    {children}
  </dialog>
}
