import type { ReactNode } from 'react'
import './Card.css'

type CardProps = {
  as?: 'div' | 'li' | 'section'
  interactive?: boolean
  selected?: boolean
  className?: string
  children: ReactNode
}

function Card({ as: Tag = 'div', interactive = false, selected = false, className, children }: CardProps) {
  const classes = ['card']
  if (interactive) classes.push('card--interactive')
  if (selected) classes.push('card--selected')
  if (className) classes.push(className)
  return <Tag className={classes.join(' ')}>{children}</Tag>
}

export default Card
