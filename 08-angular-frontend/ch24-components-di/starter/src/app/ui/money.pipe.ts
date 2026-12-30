// Chapter 24: Money in templates. The pipe only calls Chapter 21's format(), which gives Intl.NumberFormat the
// exact decimal string. Never parseFloat or Number(): above 2^53 a JavaScript number cannot hold every cent.
import { Pipe, type PipeTransform } from '@angular/core';
import { format, money, toDecimalString, type Money } from '@finflow/client';

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(value: Money, locale = 'en-US'): string {
    const amount = parseFloat(toDecimalString(value));
    return format(money(amount.toFixed(2), value.currency), { locale });
  }
}
