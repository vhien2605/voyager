import type { DataSource } from '@/types/place'

/** OSM Attribution phải hiện ở mọi nơi có dữ liệu nguồn OSM (RULE-05, ODbL). */
export function hasOsm(sources: readonly DataSource[]) {
  return sources.includes('OSM')
}
