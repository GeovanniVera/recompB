import { FormControl } from '@angular/forms';
import { isAtLeast18, minimumAge18 } from './validators';

describe('validators', () => {
  // 18:00 UTC = 12:00 in Mexico City, still 2026-11-18 locally.
  const today = new Date('2026-11-18T18:00:00Z');

  it('acepta el día exacto del cumpleaños 18', () => {
    expect(isAtLeast18('2008-11-18', today)).toBe(true);
  });

  it('rechaza a quien cumple 18 al día siguiente', () => {
    expect(isAtLeast18('2008-11-19', today)).toBe(false);
    expect(isAtLeast18('2010-01-01', today)).toBe(false);
  });

  it('rechaza fechas imposibles y textos que no son fechas', () => {
    expect(isAtLeast18('2008-02-30', today)).toBe(false);
    expect(isAtLeast18('2008-13-01', today)).toBe(false);
    expect(isAtLeast18('no-es-una-fecha', today)).toBe(false);
  });

  it('deja pasar valores vacíos: eso lo valida required', () => {
    expect(minimumAge18(new FormControl<string | null>(null))).toBeNull();
    expect(minimumAge18(new FormControl<string | null>(''))).toBeNull();
    expect(minimumAge18(new FormControl<string | null>('   '))).toBeNull();
  });

  it('devuelve minimumAge18 para un control con fecha inválida', () => {
    expect(minimumAge18(new FormControl<string | null>('2020-05-05'))).toEqual({
      minimumAge18: true,
    });
    expect(minimumAge18(new FormControl<string | null>('1990-01-01'))).toBeNull();
  });
});
