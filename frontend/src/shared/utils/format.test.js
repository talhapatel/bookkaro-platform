import { describe, expect, it } from 'vitest'
import { dayChip, duration, money, titleCase } from './format'

describe('format helpers', () => {
  it('formats rupees the Indian way', () => {
    expect(money(123456.5)).toContain('1,23,456.5')
  })
  it('formats durations', () => {
    expect(duration(148)).toBe('2h 28m')
  })
  it('builds date chips', () => {
    expect(dayChip('2026-12-08')).toEqual({ day: 'TUE', date: 8, month: 'DEC' })
  })
  it('title-cases enum names', () => {
    expect(titleCase('PENDING_PAYMENT')).toBe('Pending payment')
  })
})
