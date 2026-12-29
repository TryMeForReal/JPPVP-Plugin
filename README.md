# JPPVP

JPPVP公式プラグインです。

## 動作環境

- Minecraft / Paper 1.21.11
- Java 21

## ビルド方法

プロジェクトのディレクトリで以下のコマンドを実行してください。

```bash
gradle build
```

ビルドされたプラグインのJARファイルは `build/libs/` に生成されます。

## コマンド

| コマンド | 説明 | 権限 |
|---|---|---|
| `/jppvp` | プラグイン情報を表示します | `jppvp.admin` |
| `/jppvp reload` | プラグインの設定を再読み込みします | `jppvp.admin` |
| `/setspawn` | 現在地をスポーン地点に設定します | `jppvp.admin` |
| `/spawn` | 設定されたスポーン地点へ移動します | なし |
| `/hub` | スポーン地点と同じ場所へ移動します | なし |
| `/gmsp` | ゲームモードをスペクテイターに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmsr` | ゲームモードをサバイバルに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmad` | ゲームモードをアドベンチャーに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmcr` | ゲームモードをクリエイティブに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/offend <player> <reason> <time|perm>` | プレイヤーを一時BANまたは永久BANします | `jppvp.admin` |
| `/unoffend <player>` | BANを解除します | `jppvp.admin` |
| `/checkban <player>` | BAN情報を確認します | `jppvp.helper` |

## 設定ファイル

コマンドごとの設定は、以下のディレクトリに保存されます。

`plugins/JPPVP/config/command/`

- `setspawn.yml`：`/setspawn` のメッセージ設定
- `spawn.yml`：`/spawn` と `/hub` のメッセージ設定
- `gmsp.yml`：`/gmsp` のメッセージ設定
- `gmsr.yml`：`/gmsr` のメッセージ設定
- `gmad.yml`：`/gmad` のメッセージ設定
- `gmcr.yml`：`/gmcr` のメッセージ設定\n- `offend.yml`：BANコマンドとアニメーションの設定

## 権限

JPPVPでは、以下の権限階層を採用しています。上位の権限は、その下位にあるすべての権限を継承します。

```text
jppvp.owner
└─ jppvp.admin
   └─ jppvp.mod
      └─ jppvp.helper
         └─ jppvp.media
            └─ jppvp.plus
               └─ jppvp.default
```


## BANアニメーションのライセンス

JPPVPのBANアニメーションは [MCPvP-Ban-Animation](https://github.com/fleoxzyy/MCPvP-Ban-Animation) を参考に移植・改変しています。MITライセンスの著作権表示と許諾表示は `THIRD_PARTY_NOTICES.md` に記載しています。
