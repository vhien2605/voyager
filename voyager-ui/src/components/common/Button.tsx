import type { ButtonHTMLAttributes } from 'react'
import { cn } from '@/utils/cn'

const VARIANTS = {
  primary: 'bg-primary text-white shadow-raised hover:bg-primary-dark',
  ghost: 'text-primary hover:bg-pc',
  soft: 'bg-canvas text-ink hover:bg-line',
  // Hai kiểu dùng trên nền ảnh đậm.
  light: 'bg-white text-primary-dark shadow-raised hover:bg-pc',
  glass: 'border border-white/70 bg-primary-dark/50 text-white hover:bg-primary-dark/80',
  outline: 'border border-line bg-white text-ink shadow-soft hover:bg-pc',
}

export function Button({
  className,
  type = 'button',
  variant = 'primary',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: keyof typeof VARIANTS }) {
  return (
    <button
      type={type}
      className={cn(
        'inline-flex h-10 cursor-pointer items-center justify-center rounded-full px-5 transition focus-visible:shadow-focus focus-visible:outline-none font-display text-sm font-semibold disabled:opacity-40 aria-disabled:opacity-40',
        VARIANTS[variant],
        className,
      )}
      {...props}
    />
  )
}
