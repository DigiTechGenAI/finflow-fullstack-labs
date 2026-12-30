// Chapter 28. Which build is on the screen: the mock build says "mock"; the shipping build takes it from /config.json.
// When a support call says "it broke after the update", the footer answers "which update?".
import { InjectionToken } from '@angular/core';

export const APP_VERSION = new InjectionToken<string>('APP_VERSION');
