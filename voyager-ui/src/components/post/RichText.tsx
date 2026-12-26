import { Fragment } from 'react'
import { Link } from 'react-router'
import { hashtagPath, publicProfilePath } from '@/constants/paths'
import { personName } from '@/utils/chat'
import type { Part } from '@/utils/richText'

const LINK =
  'font-semibold text-primary hover:underline focus-visible:shadow-focus focus-visible:outline-none'

/** Hiện chữ đã tách: thẻ và tên người thành link, còn lại là chữ thuần. */
export function RichText({ parts }: { parts: Part[] }) {
  return parts.map((part, index) => {
    if (part.kind === 'text') return <Fragment key={index}>{part.raw}</Fragment>
    if (part.kind === 'tag') {
      return (
        <Link key={index} to={hashtagPath(part.tag)} className={LINK}>
          {part.raw}
        </Link>
      )
    }
    const username = part.person?.username
    const name = <bdi>{personName(part.person ?? undefined)}</bdi>
    return username ? (
      <Link key={index} to={publicProfilePath(username)} className={LINK}>
        {name}
      </Link>
    ) : (
      <span key={index} className="font-semibold">
        {name}
      </span>
    )
  })
}
