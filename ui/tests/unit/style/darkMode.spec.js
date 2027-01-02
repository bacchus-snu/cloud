// Licensed to the Apache Software Foundation (ASF) under one
// or more contributor license agreements.  See the NOTICE file
// distributed with this work for additional information
// regarding copyright ownership.  The ASF licenses this file
// to you under the Apache License, Version 2.0 (the
// "License"); you may not use this file except in compliance
// with the License.  You may obtain a copy of the License at
//
//   http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.

import fs from 'fs'
import path from 'path'
import less from 'less'

const source = path.resolve(__dirname, '../../../src/style/dark-mode.less')

describe('the dark theme', () => {
  let rules

  // the declarations of every rule that names the selector as a whole
  const declared = (selector) => rules.filter(([selectors]) => selectors.includes(selector)).map(([, body]) => body).join('')

  beforeAll(async () => {
    const { css } = await less.render(fs.readFileSync(source, 'utf8'), { javascriptEnabled: true })
    rules = css.split('}').filter(rule => rule.includes('{')).map(rule => {
      const [selectors, body] = rule.split('{')
      return [selectors.split(',').map(selector => selector.trim()), body]
    })
  })

  it('darkens the cells of an expanded table row, which carry the light background, and not the row alone', () => {
    for (const row of ['tr.ant-table-expanded-row', 'tr.ant-table-expanded-row:hover']) {
      expect(declared('.dark-mode .ant-table ' + row + ' > td')).toContain('background-color: #090c10 !important')
    }
  })

  it('has a light text and a dark line and dot for a timeline', () => {
    expect(declared('.dark-mode .ant-timeline')).toMatch(/[^-]color: rgba\(255, 255, 255, 0.65\)/)
    expect(declared('.dark-mode .ant-timeline-item-tail')).toContain('border-color: #434343')
    expect(declared('.dark-mode .ant-timeline-item-head')).toContain('background-color: #141414')
  })

  it('has a dark body, header and footer and a light title and close icon for a drawer', () => {
    for (const part of ['content', 'header']) {
      expect(declared('.dark-mode .ant-drawer-' + part)).toContain('background-color: #141414')
    }
    for (const part of ['header', 'footer']) {
      expect(declared('.dark-mode .ant-drawer-' + part)).toContain('border-color: #434343')
    }
    for (const part of ['body', 'footer', 'title', 'close']) {
      expect(declared('.dark-mode .ant-drawer-' + part)).toMatch(/[^-]color: rgba\(255, 255, 255, 0.65\)/)
    }
  })
})
