import type { ButtonHTMLAttributes } from 'react'
import { cn } from '@/utils/cn'

export function Button({
  className,
  type = 'button',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement>) {
  return <button type={type} className={cn('button', className)} {...props} />
}
