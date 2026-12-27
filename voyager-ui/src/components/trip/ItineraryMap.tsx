import 'leaflet/dist/leaflet.css'
import L, { type LatLngBoundsExpression } from 'leaflet'
import { useEffect } from 'react'
import { MapContainer, Marker, Polyline, Popup, TileLayer, useMap } from 'react-leaflet'
import { Link } from 'react-router'
import { env } from '@/config/env'
import type { ActivityView, ItineraryView } from '@/types/trip'
import { decodePolyline, type LatLng } from '@/utils/polyline'

/** Màu theo ngày khi xem cả chuyến. */
export const DAY_COLOURS = ['#006194', '#c2410c', '#15803d', '#7c3aed', '#be123c', '#0e7490']

const ATTRIBUTION =
  '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'

type Stop = { activity: ActivityView; label: number; colour: string; at: LatLng }

function icon(label: number, colour: string, title: string) {
  return L.divIcon({
    className: 'voyager-marker',
    html: `<span style="background-color:${colour}" title="${title.replace(/"/g, '&quot;')}">${label}</span>`,
    iconSize: [28, 28],
    iconAnchor: [14, 14],
  })
}

function FitBounds({ bounds }: { bounds: LatLngBoundsExpression }) {
  const map = useMap()
  const key = JSON.stringify(bounds)
  useEffect(() => {
    map.fitBounds(JSON.parse(key) as LatLngBoundsExpression, { padding: [32, 32], maxZoom: 15 })
  }, [map, key])
  return null
}

/**
 * Màn Bản đồ (FR-015), tải lười. Marker đánh số theo thứ tự trong ngày; đường từ `geometry` của
 * Travel Leg (polyline6), nguồn ESTIMATE vẽ nét đứt; ghi công OpenStreetMap luôn hiện.
 */
export default function ItineraryMap({ view, day }: { view: ItineraryView; day: number | 'ALL' }) {
  const days = view.days.filter((d) => day === 'ALL' || d.index === day)
  const stops: Stop[] = []
  const lines: { id: string; points: LatLng[]; dashed: boolean; colour: string }[] = []
  for (const d of days) {
    const colour = DAY_COLOURS[(d.index - 1) % DAY_COLOURS.length]
    const byId = new Map<string, LatLng>()
    let label = 0
    for (const a of d.activities) {
      const p = a.place
      if (a.kind !== 'PLACE' || p?.latitude == null || p.longitude == null) continue
      const at: LatLng = [p.latitude, p.longitude]
      byId.set(a.id, at)
      stops.push({ activity: a, label: ++label, colour, at })
    }
    for (const leg of d.legs) {
      const from = byId.get(leg.fromActivityId)
      const to = byId.get(leg.toActivityId)
      if (!from || !to || leg.durationSeconds === 0) continue
      lines.push({
        id: `${leg.fromActivityId}-${leg.toActivityId}`,
        points: leg.geometry ? decodePolyline(leg.geometry) : [from, to],
        dashed: leg.source === 'ESTIMATE',
        colour,
      })
    }
  }

  if (stops.length === 0)
    return (
      <p className="rounded-2xl bg-pc px-4 py-2.5 text-sm text-ink">
        Ngày này chưa có địa điểm trên bản đồ
      </p>
    )

  const bounds = stops.map((s) => s.at) as LatLngBoundsExpression
  return (
    <MapContainer
      bounds={bounds}
      boundsOptions={{ padding: [32, 32], maxZoom: 15 }}
      className="h-[28rem] w-full rounded-2xl"
      scrollWheelZoom={false}
    >
      <TileLayer url={env.mapTileUrl} attribution={ATTRIBUTION} />
      <FitBounds bounds={bounds} />
      {lines.map((l) => (
        <Polyline
          key={l.id}
          positions={l.points}
          pathOptions={{ color: l.colour, weight: 4, dashArray: l.dashed ? '6 8' : undefined }}
        />
      ))}
      {stops.map((s) => (
        <Marker
          key={s.activity.id}
          position={s.at}
          icon={icon(s.label, s.colour, s.activity.title)}
          alt={s.activity.title}
        >
          <Popup>
            <Link to={`/places/${s.activity.place!.id}`} className="font-semibold">
              {s.activity.title}
            </Link>
            <span className="block">
              {s.activity.startTime
                ? `${s.activity.startTime}–${s.activity.endTime}`
                : 'Chưa có giờ'}
            </span>
          </Popup>
        </Marker>
      ))}
    </MapContainer>
  )
}
