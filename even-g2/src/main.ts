// SPDX-License-Identifier: GPL-3.0-or-later

/** Connects the review flow to the Even Hub SDK. */
import {
  CreateStartUpPageContainer,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
} from '@evenrealities/even_hub_sdk'
import { createApi } from './api.ts'
import { Controller, type View } from './controller.ts'
import { toAction } from './events.ts'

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
  const action = toAction(event)
  if (action === 'exit') {
    void bridge.shutDownPageContainer(1)
  } else if (action === 'tap') {
    void controller.input(action)
  } else if (action && Date.now() - lastSwipe > 250) {
    // one physical swipe can be reported more than once
    lastSwipe = Date.now()
    void controller.input(action)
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
