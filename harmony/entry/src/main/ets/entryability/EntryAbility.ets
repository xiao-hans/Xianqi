import { UIAbility } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';
import { PlayerSingleton } from '../player/PlayerSingleton';

export default class EntryAbility extends UIAbility {
  private readonly playerSingleton: PlayerSingleton = PlayerSingleton.getInstance();

  onWindowStageCreate(stage: window.WindowStage): void {
    stage.loadContent('pages/Index', (error) => {
      if (error.code) {
        console.error('Cannot open library page', error.code);
      }
    });
  }
}
