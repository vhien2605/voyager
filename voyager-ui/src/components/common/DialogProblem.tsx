export function DialogProblem({ children }: { children?: string }) {
  if (!children) return null
  return (
    <p role="alert" className="mt-2 text-sm text-danger">
      {children}
    </p>
  )
}
