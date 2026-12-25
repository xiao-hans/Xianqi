import { ArkUIViewController, Compose } from 'compose';
import nativeHost from 'libentry.so';
import { catalogHost } from '../player/CatalogHost';

@Entry
@Component
struct Index {
  private controller: ArkUIViewController = nativeHost.createController(
    (command: string, ticket: string, value: string) => catalogHost.send(command, ticket, value));

  aboutToAppear(): void {
    catalogHost.setCacheDir(getContext(this).cacheDir);
  }

  build() {
    Stack() {
      Compose({
        pageId: 'Xianqi',
        controller: this.controller,
        libraryName: 'entry',
        onBackPressed: () => this.controller.onBackPress()
      })
    }.width('100%').height('100%')
  }
}
