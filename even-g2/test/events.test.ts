// SPDX-License-Identifier: GPL-3.0-or-later
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { toAction } from '../src/events.ts'

test('taps are recognised however the host reports them', () => {
  for (const source of ['sysEvent', 'textEvent'] as const) {
    assert.equal(toAction({ [source]: {} }), 'tap') // zero values are omitted
    assert.equal(toAction({ [source]: { eventType: 0 } }), 'tap')
    assert.equal(toAction({ [source]: { eventType: 3 } }), 'exit')
  }
})

test('swipes and other events', () => {
  assert.equal(toAction({ textEvent: { eventType: 1 } }), 'up')
  assert.equal(toAction({ textEvent: { eventType: 2 } }), 'down')
  assert.equal(toAction({ sysEvent: { eventType: 4 } }), null)
  assert.equal(toAction({}), null)
})
