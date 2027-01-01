// SPDX-License-Identifier: GPL-3.0-or-later

/** Connects the review flow to the Even Hub SDK. */
import {
  CreateStartUpPageContainer,
  OsEventTypeList,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
} from '@evenrealities/even_hub_sdk'
import { createApi } from './api.ts'
import { Controller, type Input, type View } from './controller.ts'

const STORAGE_KEY = 'pairingCode'
const BODY = { containerID: 1, containerName: 'body' }
const FOOTER = { containerID: 2, containerName: 'footer' }

const bridge = await waitForEvenAppBridge()
let pairingCode = (await bridge.getLocalStorage(STORAGE_KEY)) || ''

await bridge.createStartUpPageContainer(
  new CreateStartUpPageContainer({
    containerTotalNum: 2,
    textObject: [
      new TextContainerProperty({
        ...BODY, xPosition: 0, yPosition: 0, width: 576, height: 220, paddingLength: 4,
        isEventCapture: 0, content: 'Connecting to AnkiDroid…',
      }),
      // the footer captures input: its text never overflows, so every swipe is reported
      new TextContainerProperty({
        ...FOOTER, xPosition: 0, yPosition: 222, width: 576, height: 66, paddingLength: 4,
        isEventCapture: 1, content: ' ',
      }),
    ],
  }),
)

const mirror = document.querySelector<HTMLPreElement>('#mirror')!

async function render(view: View): Promise<void> {
  mirror.textContent = `${view.body}\n\n${view.footer}`
  // empty content leaves the old text on screen
  await send(new TextContainerUpgrade({ ...BODY, content: view.body || ' ' }))
  await send(new TextContainerUpgrade({ ...FOOTER, content: view.footer || ' ' }))
}

/** Throws if the text can't be sent, so that the controller doesn't act on a screen nobody saw */
async function send(text: TextContainerUpgrade): Promise<void> {
  for (let attempt = 0; attempt < 3; attempt++) {
    if (await bridge.textContainerUpgrade(text)) return
    await new Promise((resolve) => setTimeout(resolve, 250))
  }
  throw new Error('The glasses did not accept the text')
}

const controller = new Controller(createApi(() => pairingCode), render)

let lastSwipe = 0

bridge.onEvenHubEvent((event) => {
  if (event.textEvent) {
    const type = event.textEvent.eventType
    const input: Input | null =
      type === OsEventTypeList.SCROLL_TOP_EVENT ? 'up' : type === OsEventTypeList.SCROLL_BOTTOM_EVENT ? 'down' : null
    // one physical swipe can be reported more than once
    if (input && Date.now() - lastSwipe > 250) {
      lastSwipe = Date.now()
      void controller.input(input)
    }
    return
  }
  if (!event.sysEvent) return
  // the host omits zero values, and CLICK_EVENT is 0
  switch (event.sysEvent.eventType ?? OsEventTypeList.CLICK_EVENT) {
    case OsEventTypeList.CLICK_EVENT:
      void controller.input('tap')
      break
    case OsEventTypeList.DOUBLE_CLICK_EVENT:
      void bridge.shutDownPageContainer(1)
      break
  }
})

const form = document.querySelector<HTMLFormElement>('#pairing')!
const codeInput = document.querySelector<HTMLInputElement>('#code')!
codeInput.value = pairingCode
form.addEventListener('submit', (event) => {
  event.preventDefault()
  pairingCode = codeInput.value.trim().toUpperCase()
  void bridge.setLocalStorage(STORAGE_KEY, pairingCode)
  void controller.start()
})

await controller.start()
