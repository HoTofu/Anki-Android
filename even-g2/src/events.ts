// SPDX-License-Identifier: GPL-3.0-or-later

/** Reads the gestures from Even Hub events. */
import type { Input } from './controller.ts'

export type Action = Input | 'exit'

/** The values of the SDK's `OsEventTypeList`, which can't be imported outside a WebView */
const CLICK = 0
const SCROLL_TOP = 1
const SCROLL_BOTTOM = 2
const DOUBLE_CLICK = 3

export interface HubEvent {
  textEvent?: { eventType?: number }
  sysEvent?: { eventType?: number }
}

export function toAction(event: HubEvent): Action | null {
  const source = event.textEvent ?? event.sysEvent
  if (!source) return null
  // the host omits zero values, and CLICK_EVENT is 0
  switch (source.eventType ?? CLICK) {
    case CLICK:
      return 'tap'
    case DOUBLE_CLICK:
      return 'exit'
    case SCROLL_TOP:
      return 'up'
    case SCROLL_BOTTOM:
      return 'down'
    default:
      return null
  }
}
