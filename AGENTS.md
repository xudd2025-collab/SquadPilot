# USB 交付

用户要求通过 USB 交付 APK 时，传到手机 Download 目录并核对 SHA-256。传输成功后立即打开系统安装确认页，留给用户点击安装。vivo X300 可使用下列命令，其中 $apk 为实际文件名。

```powershell
& $adb -d shell am start -W -a android.intent.action.VIEW -d "file:///sdcard/Download/$apk" -t application/vnd.android.package-archive
```
