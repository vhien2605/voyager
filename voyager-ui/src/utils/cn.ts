/** Ghép className, bỏ qua giá trị rỗng. */
export const cn = (...classes: Array<string | false | null | undefined>) =>
  classes.filter(Boolean).join(' ')
