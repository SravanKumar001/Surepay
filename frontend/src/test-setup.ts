import { afterEach } from 'vitest'
import { cleanup } from '@testing-library/react'

// vitest.config has globals: false, so @testing-library/react's automatic
// cleanup (which only self-registers when it detects test-framework
// globals) never runs on its own — without this, each test's rendered DOM
// would still be mounted when the next test starts.
afterEach(() => {
  cleanup()
})
