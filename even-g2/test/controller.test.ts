// SPDX-License-Identifier: GPL-3.0-or-later
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { type Api, ApiError, type State } from '../src/api.ts'
import { Controller } from '../src/controller.ts'
import { paginate, width } from '../src/text.ts'

const state = (turn: number, extra: Partial<State> = {}): State => ({
  card: { turn, question: `question ${turn}`, answer: `answer ${turn}`, intervals: ['1m', '6m', '10m', '4d'] },
  new: 1, learn: 0, review: 2, canUndo: false, ...extra,
})

function fake(overrides: Partial<Api> = {}) {
  const answers: [number, number][] = []
  const api: Api = {
    decks: async () => [{ id: '1', name: 'Default', new: 1, learn: 0, review: 2 }],
    select: async () => state(1),
    card: async () => state(9),
    answer: async (turn, rating) => (answers.push([turn, rating]), state(turn + 1)),
    undo: async () => state(1),
    ...overrides,
  }
  return { answers, controller: new Controller(api, () => {}) }
}

async function toAnswer(controller: Controller) {
  await controller.start()
  await controller.input('tap') // pick the deck
  await controller.input('tap') // show the answer
}

test('two taps answer Good', async () => {
  const { controller, answers } = fake()
  await toAnswer(controller)
  assert.match(controller.view().footer, /\[Good\].*\n.*10m/)
  await controller.input('tap')
  assert.deepEqual(answers, [[1, 3]])
  assert.equal(controller.view().body, 'question 2')
})

test('swiping moves between ratings', async () => {
  const { controller, answers } = fake()
  await toAnswer(controller)
  await controller.input('up')
  await controller.input('up')
  await controller.input('up') // stops at Again
  await controller.input('tap')
  assert.deepEqual(answers, [[1, 1]])
})

test('a second tap while answering is ignored', async () => {
  const { controller, answers } = fake()
  await toAnswer(controller)
  await Promise.all([controller.input('tap'), controller.input('tap')])
  assert.equal(answers.length, 1)
})

test('a stale card is replaced by the current one', async () => {
  const { controller } = fake({ answer: async () => { throw new ApiError(409, 'stale') } })
  await toAnswer(controller)
  await controller.input('tap')
  assert.equal(controller.view().body, 'question 9')
})

test('an unreachable app can be retried', async () => {
  let fail = true
  const { controller } = fake({ decks: async () => { if (fail) throw new TypeError('offline'); return [] } })
  await controller.start()
  assert.match(controller.view().body, /Can't reach/)
  fail = false
  await controller.input('tap')
  assert.match(controller.view().body, /No cards due/)
})

test('pages fit the screen, including text without spaces', () => {
  const pages = paginate(`${'word '.repeat(200)}\n${'漢'.repeat(100)}`)
  assert.ok(pages.length > 1)
  for (const page of pages) {
    assert.ok(page.split('\n').length <= 7)
    for (const line of page.split('\n')) assert.ok(width(line) <= 40, line)
  }
})
