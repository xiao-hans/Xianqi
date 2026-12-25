import { media } from '@kit.MediaKit';

/**
 * Process-wide strict singleton owning the sole HarmonyOS AVPlayer instance.
 */
export class PlayerSingleton {
  private static instance: PlayerSingleton | null = null;
  private player: media.AVPlayer | null = null;
  private createPromise: Promise<media.AVPlayer> | null = null;
  private creationCount: number = 0;

  private constructor() {}

  public static getInstance(): PlayerSingleton {
    if (PlayerSingleton.instance === null) {
      PlayerSingleton.instance = new PlayerSingleton();
    }
    return PlayerSingleton.instance;
  }

  public async getOrCreatePlayer(): Promise<media.AVPlayer> {
    if (this.player !== null) {
      return this.player;
    }
    if (this.createPromise !== null) {
      return this.createPromise;
    }
    this.createPromise = media.createAVPlayer().then((created: media.AVPlayer) => {
      this.player = created;
      this.creationCount += 1;
      return created;
    }).catch((err: Error) => {
      this.createPromise = null;
      throw err;
    });
    return this.createPromise;
  }

  public getCurrentPlayer(): media.AVPlayer | null {
    return this.player;
  }

  public getCreationCount(): number {
    return this.creationCount;
  }

  public async pause(): Promise<void> {
    if (this.player !== null) {
      await this.player.pause();
    }
  }

  public async stop(): Promise<void> {
    if (this.player !== null) {
      await this.player.stop();
    }
  }

  public async release(): Promise<void> {
    const current = this.player;
    this.player = null;
    this.createPromise = null;
    if (current !== null) {
      await current.release();
    }
  }
}
