// SPDX-License-Identifier: GPL-3.0-or-later

/** Client for the API served by AnkiDroid's GlassesReviewService. */

/** Must match GlassesReviewService.PORT and app.json */
export const BASE_URL = 'http://127.0.0.1:47823'

export interface Deck {
  id: string
  name: string
  new: number
  learn: number
  review: number
}

export interface Card {
  turn: number
  question: string
  answer: string
  intervals: string[]
}

export interface State {
  card: Card | null
  new: number
  learn: number
  review: number
  canUndo: boolean
}

export class ApiError extends Error {
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export interface Api {
  decks(): Promise<Deck[]>
  select(deckId: string): Promise<State>
  card(): Promise<State>
  answer(turn: number, rating: number): Promise<State>
  undo(): Promise<State>
}

export function createApi(pairingCode: () => string, baseUrl = BASE_URL): Api {
  async function call<T>(path: string, form?: Record<string, string>): Promise<T> {
    const response = await fetch(baseUrl + path, {
      method: form ? 'POST' : 'GET',
      headers: { Authorization: `Bearer ${pairingCode()}` },
      body: form ? new URLSearchParams(form) : undefined,
      signal: AbortSignal.timeout(8000),
    })
    const json = await response.json()
    if (!response.ok) throw new ApiError(response.status, json.error ?? response.statusText)
    return json as T
  }

  return {
    decks: async () => (await call<{ decks: Deck[] }>('/v1/decks')).decks,
    select: (deckId) => call('/v1/select', { deckId }),
    card: () => call('/v1/card'),
    answer: (turn, rating) => call('/v1/answer', { turn: String(turn), rating: String(rating) }),
    undo: () => call('/v1/undo', {}),
  }
}
