; Per-user installer: no administrator rights needed.
Unicode true
!include MUI2.nsh
Name "Pocket HL2"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\PocketHL2"
InstallDirRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\PocketHL2" "InstallLocation"
RequestExecutionLevel user
SetCompressor /SOLID lzma
!define MUI_ICON "app.ico"
!define MUI_UNICON "app.ico"
!define MUI_FINISHPAGE_RUN "$INSTDIR\PocketHL2.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Start Pocket HL2"
!define MUI_COMPONENTSPAGE_NODESC
!insertmacro MUI_PAGE_COMPONENTS
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
VIProductVersion "1.0.1.0"
VIAddVersionKey "ProductName" "Pocket HL2"
VIAddVersionKey "FileDescription" "Pocket HL2 setup"
VIAddVersionKey "FileVersion" "1.0.1"
VIAddVersionKey "LegalCopyright" "GPL-3.0-or-later"
!define UN "Software\Microsoft\Windows\CurrentVersion\Uninstall\PocketHL2"

!macro CheckRunning
  again:
  FindWindow $0 "SunAwtFrame" "Pocket HL2"
  IntCmp $0 0 clear
  MessageBox MB_OKCANCEL|MB_ICONEXCLAMATION "Close Pocket HL2, then click OK." /SD IDCANCEL IDOK again
  Abort
  clear:
!macroend

Section "Pocket HL2" Main
  SectionIn RO
  !insertmacro CheckRunning
  RMDir /r "$INSTDIR\runtime"
  SetOutPath "$INSTDIR"
  File /r "${APP}\*.*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\Pocket HL2.lnk" "$INSTDIR\PocketHL2.exe"
  WriteRegStr HKCU "${UN}" "DisplayName" "Pocket HL2"
  WriteRegStr HKCU "${UN}" "DisplayVersion" "1.0.1"
  WriteRegStr HKCU "${UN}" "DisplayIcon" "$INSTDIR\PocketHL2.exe"
  WriteRegStr HKCU "${UN}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${UN}" "InstallLocation" "$INSTDIR"
  WriteRegDWORD HKCU "${UN}" "EstimatedSize" 110000
  WriteRegDWORD HKCU "${UN}" "NoModify" 1
  WriteRegDWORD HKCU "${UN}" "NoRepair" 1
SectionEnd
Section "Desktop shortcut"
  CreateShortcut "$DESKTOP\Pocket HL2.lnk" "$INSTDIR\PocketHL2.exe"
SectionEnd
Section "Uninstall"
  !insertmacro CheckRunning
  RMDir /r "$INSTDIR\runtime"
  Delete "$INSTDIR\PocketHL2.exe"
  Delete "$INSTDIR\PocketHL2.jar"
  Delete "$INSTDIR\README.txt"
  Delete "$INSTDIR\COPYING.txt"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\Pocket HL2.lnk"
  Delete "$DESKTOP\Pocket HL2.lnk"
  DeleteRegKey HKCU "${UN}"
SectionEnd
