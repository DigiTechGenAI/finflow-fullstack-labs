import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { showStartupFailure } from './app/core/startup-failure';

// Chapter 28: if start-up fails (for example a bad /config.json), say so on the page, not only in the console.
bootstrapApplication(App, appConfig)
  .catch((error: unknown) => showStartupFailure(error));
