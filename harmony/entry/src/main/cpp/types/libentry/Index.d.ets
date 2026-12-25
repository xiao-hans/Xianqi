import { ArkUIViewController } from 'compose';

export const createController: (send: (command: string, ticket: string, value: string) => void) => ArkUIViewController;
export const catalogEvent: (event: string, ticket: string, value: string) => void;
