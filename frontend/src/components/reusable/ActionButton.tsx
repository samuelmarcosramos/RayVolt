import type { ButtonHTMLAttributes } from 'react'
import './ActionButton.css'

type Props = ButtonHTMLAttributes<HTMLButtonElement> & { pending?: boolean; emphasis?: 'primary' | 'neutral' }
export default function ActionButton({ pending = false, emphasis = 'neutral', children, className = '', ...props }: Props) {
  return <button {...props} type={props.type ?? 'button'} disabled={props.disabled || pending}
    aria-busy={pending} className={`action-button action-button-${emphasis} ${className}`}>
    {children}
  </button>
}
