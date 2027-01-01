// SPDX-License-Identifier: GPL-3.0-or-later

/**
 * The review flow, independent of the glasses SDK.
 *
 * Gestures: tap acts, swipes move (between pages of a question, or between choices).
 * Double tap, which exits the app, is handled by the caller.
 */
import { type Api, ApiError, type Card, type Deck, type State } from './api.ts'
import { paginate, ROWS, shorten, wrap } from './text.ts'

export type Input = 'tap' | 'up' | 'down'

export interface View {
  body: string
  footer: string
}

type Choice = 'Again' | 'Hard' | 'Good' | 'Easy' | 'More' | 'Undo' | 'Decks'

type Screen =
  | { name: 'loading' }
  | { name: 'decks'; decks: Deck[]; cursor: number }
  | { name: 'question'; state: State; card: Card; page: number }
  | { name: 'answer'; state: State; card: Card; page: number; cursor: number }
  | { name: 'done'; canUndo: boolean }
  | { name: 'error'; message: string }

const RATINGS: Choice[] = ['Again', 'Hard', 'Good', 'Easy']
const GOOD = 2

export class Controller {
  private api: Api
  private render: (view: View) => unknown
  private screen: Screen = { name: 'loading' }
  /** The request or redraw in progress. Gestures made until it's done are ignored. */
  private pending: Promise<void> | null = null
  /** The glasses may not show the current screen, so a gesture must not act on it */
  private unseen = false

  constructor(api: Api, render: (view: View) => unknown) {
    this.api = api
    this.render = render
  }

  /** Shows the decks with cards due. Also used to recover from errors. */
  start(): Promise<void> {
    // unlike a gesture, this must not be dropped: the pairing code may have just changed
    if (this.pending) return this.pending.then(() => this.start())
    return this.run(() => this.showDecks())
  }

  input(input: Input): Promise<void> {
    if (this.pending) return Promise.resolve()
    if (this.unseen) return this.draw()
    const screen = this.screen
    switch (screen.name) {
      case 'loading':
        return Promise.resolve()
      case 'error':
        return input === 'tap' ? this.start() : Promise.resolve()
      case 'done':
        if (input === 'tap') return this.start()
        if (input === 'up' && screen.canUndo) return this.run(async () => this.show(await this.api.undo()))
        return Promise.resolve()
      case 'decks': {
        if (input === 'tap') {
          const deck = screen.decks[screen.cursor]
          if (!deck) return this.start()
          return this.run(async () => this.show(await this.api.select(deck.id)))
        }
        screen.cursor = clamp(screen.cursor + (input === 'up' ? -1 : 1), screen.decks.length)
        return this.draw()
      }
      case 'question': {
        const pages = paginate(screen.card.question)
        if (input === 'up') screen.page = clamp(screen.page - 1, pages.length)
        else if (input === 'down') screen.page = clamp(screen.page + 1, pages.length)
        else if (screen.page < pages.length - 1) screen.page++
        else this.screen = { ...screen, name: 'answer', page: 0, cursor: GOOD }
        return this.draw()
      }
      case 'answer': {
        const choices = this.choices(screen)
        if (input !== 'tap') {
          screen.cursor = clamp(screen.cursor + (input === 'up' ? -1 : 1), choices.length)
          return this.draw()
        }
        return this.choose(screen, choices[screen.cursor]!)
      }
    }
  }

  private choose(screen: Extract<Screen, { name: 'answer' }>, choice: Choice): Promise<void> {
    if (choice === 'More') {
      screen.page = (screen.page + 1) % paginate(screen.card.answer).length
      return this.draw()
    }
    if (choice === 'Decks') return this.start()
    if (choice === 'Undo') return this.run(async () => this.show(await this.api.undo()))
    const rating = RATINGS.indexOf(choice) + 1
    return this.run(async () => this.show(await this.api.answer(screen.card.turn, rating)))
  }

  private choices(screen: Extract<Screen, { name: 'answer' }>): Choice[] {
    const more: Choice[] = paginate(screen.card.answer).length > 1 ? ['More'] : []
    const undo: Choice[] = screen.state.canUndo ? ['Undo'] : []
    return [...RATINGS, ...more, ...undo, 'Decks']
  }

  private async showDecks(): Promise<void> {
    this.screen = { name: 'decks', decks: await this.api.decks(), cursor: 0 }
  }

  private show(state: State): void {
    this.screen = state.card
      ? { name: 'question', state, card: state.card, page: 0 }
      : { name: 'done', canUndo: state.canUndo }
  }

  private run(action: () => Promise<void>): Promise<void> {
    return this.exclusively(async () => {
      try {
        try {
          await action()
        } catch (error) {
          // the card was answered or changed on the phone: show what's current now
          if (error instanceof ApiError && error.status === 409) this.show(await this.api.card())
          else throw error
        }
      } catch (error) {
        this.screen = { name: 'error', message: describe(error) }
      }
      await this.paint()
    })
  }

  /** Redraws without a request */
  private draw(): Promise<void> {
    return this.exclusively(() => this.paint())
  }

  private exclusively(task: () => Promise<void>): Promise<void> {
    const pending = task().finally(() => {
      this.pending = null
    })
    this.pending = pending
    return pending
  }

  private async paint(): Promise<void> {
    // yield first, so that `pending` is set before anything else can happen
    await null
    try {
      await this.render(this.view())
      this.unseen = false
    } catch {
      this.unseen = true
    }
  }

  view(): View {
    const screen = this.screen
    switch (screen.name) {
      case 'loading':
        return { body: 'Connecting to AnkiDroid…', footer: '' }
      case 'error':
        return { body: wrap(screen.message).slice(0, ROWS).join('\n'), footer: 'Tap: retry' }
      case 'done':
        return { body: 'Deck finished for now.', footer: screen.canUndo ? 'Tap: decks   Swipe up: undo' : 'Tap: decks' }
      case 'decks': {
        if (screen.decks.length === 0) return { body: 'No cards due. Well done!', footer: 'Tap: refresh' }
        const first = Math.floor(screen.cursor / ROWS) * ROWS
        const body = screen.decks
          .slice(first, first + ROWS)
          .map((deck, i) => {
            const marker = first + i === screen.cursor ? '> ' : '   '
            const name = shorten(deck.name, 22)
            return `${marker}${name}  ${deck.new}/${deck.learn}/${deck.review}`
          })
          .join('\n')
        return { body, footer: 'Swipe: move   Tap: review\nCounts: new/learning/review' }
      }
      case 'question': {
        const pages = paginate(screen.card.question)
        const { state } = screen
        const action = screen.page < pages.length - 1 ? `more (${screen.page + 1}/${pages.length})` : 'show answer'
        return { body: pages[screen.page]!, footer: `Tap: ${action}\nNew ${state.new}  Lrn ${state.learn}  Rev ${state.review}` }
      }
      case 'answer': {
        const pages = paginate(screen.card.answer)
        const choices = this.choices(screen)
        const selected = choices[screen.cursor]!
        const row = choices.map((choice, i) => (i === screen.cursor ? `[${choice}]` : choice)).join(' ')
        const hint = RATINGS.includes(selected)
          ? `Next review: ${screen.card.intervals[screen.cursor]}`
          : selected === 'More'
            ? `Page ${screen.page + 1}/${pages.length}`
            : `Tap: ${selected.toLowerCase()}`
        return { body: pages[screen.page]!, footer: `${row}\n${hint}` }
      }
    }
  }
}

const clamp = (index: number, length: number): number => Math.max(0, Math.min(index, length - 1))

function describe(error: unknown): string {
  if (error instanceof ApiError) {
    return error.status === 401
      ? 'Wrong pairing code. Enter it in the plugin on your phone.'
      : `AnkiDroid: ${error.message}`
  }
  return "Can't reach AnkiDroid. Start Even G2 glasses in its Advanced settings."
}
