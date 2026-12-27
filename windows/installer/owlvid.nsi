; makensis -DDIR=<program folder> -DOUT=<OWLVID-Setup.exe> owlvid.nsi
; بيتسطّب للمستخدم نفسه من غير صلاحيات المدير.
Unicode true
!ifndef VERSION
  !define VERSION "1.0.0"
!endif
!include MUI2.nsh
!include x64.nsh
!include WinVer.nsh
Name "OWLVID"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\OWLVID"
RequestExecutionLevel user
SetCompressor /SOLID lzma
SetCompressorDictSize 64
BrandingText "by OWLEMAR"
ShowInstDetails nevershow
ShowUninstDetails nevershow
ManifestDPIAware true
ManifestSupportedOS all
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=1025 "ProductName" "OWLVID"
VIAddVersionKey /LANG=1025 "FileDescription" "OWLVID Setup"
VIAddVersionKey /LANG=1025 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1025 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=1025 "CompanyName" "OWLEMAR"
VIAddVersionKey /LANG=1025 "LegalCopyright" "© 2026 OWLEMAR"
!define UN "Software\Microsoft\Windows\CurrentVersion\Uninstall\OWLVID"

!define MUI_ICON "..\res\owlvid.ico"
!define MUI_UNICON "..\res\owlvid.ico"
!define MUI_WELCOMEFINISHPAGE_BITMAP "side.bmp"
!define MUI_UNWELCOMEFINISHPAGE_BITMAP "side.bmp"
!define MUI_WELCOMEPAGE_TITLE "أهلًا بيك في مشغّل البومة"
!define MUI_WELCOMEPAGE_TEXT "هيتسطّب على حسابك في الجهاز ده، وفيديوهاتك هتفضل في مكانها زي ما هي.$\r$\n$\r$\nاضغط «تثبيت» عشان تبدأ."
!define MUI_INSTFILESPAGE_FINISHHEADER_TEXT "خلصنا"
!define MUI_INSTFILESPAGE_FINISHHEADER_SUBTEXT "البرنامج جاهز."
!define MUI_FINISHPAGE_TITLE "البرنامج جاهز"
!define MUI_FINISHPAGE_TEXT "هتلاقيه في قايمة ابدأ، وكليك يمين على أي فيديو بيوريه في «فتح باستخدام»."
!define MUI_FINISHPAGE_RUN "$INSTDIR\OWLVID.exe"
!define MUI_FINISHPAGE_RUN_TEXT "افتح البرنامج دلوقتي"
!define MUI_FINISHPAGE_SHOWREADME ""
!define MUI_FINISHPAGE_SHOWREADME_TEXT "حط أيقونة على سطح المكتب"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION desktop
!insertmacro MUI_PAGE_WELCOME
!define MUI_PAGE_HEADER_TEXT "بيتثبّت دلوقتي"
!define MUI_PAGE_HEADER_SUBTEXT "ثواني ويخلص."
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!define MUI_PAGE_HEADER_TEXT "شيل البرنامج"
!define MUI_PAGE_HEADER_SUBTEXT "فيديوهاتك هتفضل في مكانها."
!define MUI_UNCONFIRMPAGE_TEXT_TOP "هيتشال من الجهاز. اضغط «شيل البرنامج» عشان تكمّل."
!define MUI_UNCONFIRMPAGE_TEXT_LOCATION "المكان:"
!insertmacro MUI_UNPAGE_CONFIRM
!define MUI_PAGE_HEADER_TEXT "بيتشال دلوقتي"
!define MUI_PAGE_HEADER_SUBTEXT "ثواني ويخلص."
!define MUI_UNINSTFILESPAGE_FINISHHEADER_TEXT "خلصنا"
!define MUI_UNINSTFILESPAGE_FINISHHEADER_SUBTEXT "البرنامج اتشال."
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Arabic"
SetFont /LANG=1025 "Segoe UI" 9
InstallButtonText "تثبيت"
UninstallButtonText "شيل البرنامج"
Caption "تثبيت OWLVID"
UninstallCaption "شيل OWLVID"

Function .onInit
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    MessageBox MB_OK|MB_ICONSTOP|MB_RTLREADING|MB_RIGHT "البرنامج محتاج ويندوز 10 أو 11 بنظام 64 بت." /SD IDOK
    Abort
  ${EndIf}
  SetRegView 64
FunctionEnd

Function desktop
  CreateShortcut "$DESKTOP\OWLVID.lnk" "$INSTDIR\OWLVID.exe"
FunctionEnd

; بيقفل النسخة المفتوحة ويستنى لحد ما ملفها يفضى
!macro CLOSE_RUNNING
  ${If} ${FileExists} "$INSTDIR\OWLVID.exe"
    ExecWait '"$INSTDIR\OWLVID.exe" --quit'
    StrCpy $1 0
    ${Do}
      ClearErrors
      FileOpen $0 "$INSTDIR\OWLVID.exe" a
      ${IfNot} ${Errors}
        FileClose $0
        ${ExitDo}
      ${EndIf}
      Sleep 250
      IntOp $1 $1 + 1
    ${LoopUntil} $1 > 40
    ${If} $1 > 40
      MessageBox MB_OK|MB_ICONEXCLAMATION|MB_RTLREADING|MB_RIGHT "البرنامج لسه مفتوح. اقفله وجرّب تاني." /SD IDOK
      Abort
    ${EndIf}
  ${EndIf}
!macroend

!macro REMOVE_PROGRAM
  Delete "$INSTDIR\*.dll"
  Delete "$INSTDIR\OWLVID.exe"
  Delete "$INSTDIR\qt.conf"
  RMDir /r "$INSTDIR\qml"
  RMDir /r "$INSTDIR\plugins"
  RMDir /r "$INSTDIR\fonts"
  RMDir /r "$INSTDIR\licenses"
!macroend

Section "OWLVID"
  !insertmacro CLOSE_RUNNING
  !insertmacro REMOVE_PROGRAM
  SetOutPath "$INSTDIR"
  File /r "${DIR}/*"
  WriteUninstaller "$INSTDIR\uninstall.exe"
  CreateShortcut "$SMPROGRAMS\OWLVID.lnk" "$INSTDIR\OWLVID.exe"
  ExecWait '"$INSTDIR\OWLVID.exe" --register'
  WriteRegStr HKCU "${UN}" "DisplayName" "OWLVID"
  WriteRegStr HKCU "${UN}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UN}" "Publisher" "OWLEMAR"
  WriteRegStr HKCU "${UN}" "DisplayIcon" "$INSTDIR\OWLVID.exe"
  WriteRegStr HKCU "${UN}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UN}" "UninstallString" '"$INSTDIR\uninstall.exe"'
  WriteRegStr HKCU "${UN}" "QuietUninstallString" '"$INSTDIR\uninstall.exe" /S'
  WriteRegDWORD HKCU "${UN}" "NoModify" 1
  WriteRegDWORD HKCU "${UN}" "NoRepair" 1
  SectionGetSize 0 $0
  WriteRegDWORD HKCU "${UN}" "EstimatedSize" $0
SectionEnd

Function un.onInit
  SetRegView 64
FunctionEnd

Section "Uninstall"
  !insertmacro CLOSE_RUNNING
  ExecWait '"$INSTDIR\OWLVID.exe" --unregister'
  !insertmacro REMOVE_PROGRAM
  Delete "$INSTDIR\uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\OWLVID.lnk"
  Delete "$DESKTOP\OWLVID.lnk"
  RMDir /r "$LOCALAPPDATA\OWLVID\cache"
  RMDir "$LOCALAPPDATA\OWLVID"
  DeleteRegKey HKCU "${UN}"
  MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2|MB_RTLREADING|MB_RIGHT "‏أمسح كمان قوايم التشغيل وأماكن المشاهدة المحفوظة؟‏$\r$\n‏فيديوهاتك نفسها مش هتتمسح.‏" /SD IDNO IDNO +3
  Delete "$APPDATA\OWLVID\owlvid.json*"
  RMDir "$APPDATA\OWLVID"
SectionEnd
