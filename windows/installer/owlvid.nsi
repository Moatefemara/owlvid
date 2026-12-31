; makensis -DDIR=<program folder> -DOUT=<OWLVID-Setup.exe> owlvid.nsi
; بيتسطّب للمستخدم نفسه من غير صلاحيات المدير.
Unicode true
!ifndef VERSION
  !define VERSION "2.2.0"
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
VIAddVersionKey /LANG=1033 "ProductName" "OWLVID"
VIAddVersionKey /LANG=1025 "FileDescription" "OWLVID Setup"
VIAddVersionKey /LANG=1033 "FileDescription" "OWLVID Setup"
VIAddVersionKey /LANG=1025 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1033 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1025 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=1033 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=1025 "CompanyName" "OWLEMAR"
VIAddVersionKey /LANG=1033 "CompanyName" "OWLEMAR"
VIAddVersionKey /LANG=1025 "LegalCopyright" "© 2026 OWLEMAR"
VIAddVersionKey /LANG=1033 "LegalCopyright" "© 2026 OWLEMAR"
!define UN "Software\Microsoft\Windows\CurrentVersion\Uninstall\OWLVID"

!define MUI_ICON "..\res\owlvid.ico"
!define MUI_UNICON "..\res\owlvid.ico"
!define MUI_WELCOMEFINISHPAGE_BITMAP "side.bmp"
!define MUI_UNWELCOMEFINISHPAGE_BITMAP "side.bmp"
!define MUI_WELCOMEPAGE_TITLE "$(T_HELLO)"
!define MUI_WELCOMEPAGE_TEXT "$(T_HELLO2)"
!define MUI_INSTFILESPAGE_FINISHHEADER_TEXT "$(T_DONE)"
!define MUI_INSTFILESPAGE_FINISHHEADER_SUBTEXT "$(T_READY)"
!define MUI_FINISHPAGE_TITLE "$(T_READY2)"
!define MUI_FINISHPAGE_TEXT "$(T_WHERE)"
!define MUI_FINISHPAGE_RUN "$INSTDIR\OWLVID.exe"
!define MUI_FINISHPAGE_RUN_TEXT "$(T_RUN)"
!define MUI_FINISHPAGE_SHOWREADME ""
!define MUI_FINISHPAGE_SHOWREADME_TEXT "$(T_DESK)"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION desktop
!insertmacro MUI_PAGE_WELCOME
!define MUI_PAGE_HEADER_TEXT "$(T_ING)"
!define MUI_PAGE_HEADER_SUBTEXT "$(T_SECS)"
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!define MUI_PAGE_HEADER_TEXT "$(T_REM)"
!define MUI_PAGE_HEADER_SUBTEXT "$(T_STAY)"
!define MUI_UNCONFIRMPAGE_TEXT_TOP "$(T_REMQ)"
!define MUI_UNCONFIRMPAGE_TEXT_LOCATION "$(T_PLACE)"
!insertmacro MUI_UNPAGE_CONFIRM
!define MUI_PAGE_HEADER_TEXT "$(T_REMING)"
!define MUI_PAGE_HEADER_SUBTEXT "$(T_SECS)"
!define MUI_UNINSTFILESPAGE_FINISHHEADER_TEXT "$(T_DONE)"
!define MUI_UNINSTFILESPAGE_FINISHHEADER_SUBTEXT "$(T_GONE)"
!insertmacro MUI_UNPAGE_INSTFILES
!define MUI_LANGDLL_WINDOWTITLE "OWLVID"
!define MUI_LANGDLL_INFO "اختار اللغة$\r$\nChoose the language"
!insertmacro MUI_LANGUAGE "Arabic"
!insertmacro MUI_LANGUAGE "English"
SetFont /LANG=1025 "Segoe UI" 9
SetFont /LANG=1033 "Segoe UI" 9
LangString T_HELLO 1025 "أهلًا بيك في مشغّل البومة"
LangString T_HELLO 1033 "Welcome to OWLVID"
LangString T_HELLO2 1025 "هيتسطّب على حسابك في الجهاز ده، وفيديوهاتك هتفضل في مكانها زي ما هي.$\r$\n$\r$\nاضغط «تثبيت» عشان تبدأ."
LangString T_HELLO2 1033 "OWLVID will be installed for your account on this computer. Your videos stay where they are.$\r$\n$\r$\nPress Install to start."
LangString T_DONE 1025 "خلصنا"
LangString T_DONE 1033 "Done"
LangString T_READY 1025 "البرنامج جاهز."
LangString T_READY 1033 "OWLVID is ready."
LangString T_READY2 1025 "البرنامج جاهز"
LangString T_READY2 1033 "OWLVID is ready"
LangString T_WHERE 1025 "هتلاقيه في قايمة ابدأ، وكليك يمين على أي فيديو بيوريه في «فتح باستخدام»."
LangString T_WHERE 1033 "You will find it in the Start menu, and under Open with when you right-click any video."
LangString T_RUN 1025 "افتح البرنامج دلوقتي"
LangString T_RUN 1033 "Open OWLVID now"
LangString T_DESK 1025 "حط أيقونة على سطح المكتب"
LangString T_DESK 1033 "Put an icon on the desktop"
LangString T_ING 1025 "بيتثبّت دلوقتي"
LangString T_ING 1033 "Installing"
LangString T_SECS 1025 "ثواني ويخلص."
LangString T_SECS 1033 "This takes a few seconds."
LangString T_REM 1025 "شيل البرنامج"
LangString T_REM 1033 "Uninstall"
LangString T_STAY 1025 "فيديوهاتك هتفضل في مكانها."
LangString T_STAY 1033 "Your videos stay where they are."
LangString T_REMQ 1025 "هيتشال من الجهاز. اضغط «شيل البرنامج» عشان تكمّل."
LangString T_REMQ 1033 "OWLVID will be removed from this computer. Press Uninstall to continue."
LangString T_PLACE 1025 "المكان:"
LangString T_PLACE 1033 "Location:"
LangString T_REMING 1025 "بيتشال دلوقتي"
LangString T_REMING 1033 "Uninstalling"
LangString T_GONE 1025 "البرنامج اتشال."
LangString T_GONE 1033 "OWLVID was removed."
LangString T_BTN 1025 "تثبيت"
LangString T_BTN 1033 "Install"
LangString T_CAP 1025 "تثبيت OWLVID"
LangString T_CAP 1033 "OWLVID Setup"
LangString T_UNCAP 1025 "شيل OWLVID"
LangString T_UNCAP 1033 "Uninstall OWLVID"
InstallButtonText "$(T_BTN)"
UninstallButtonText "$(T_REM)"
Caption "$(T_CAP)"
UninstallCaption "$(T_UNCAP)"

; اللغة: اللي مختارها في البرنامج. واللي بيحدّث من إصدار قديم يفضل على العربي. وأول مرة بيتسأل.
Function .onInit
  SetRegView 64
  StrCpy $LANGUAGE 1025
  ReadRegStr $0 HKCU "Software\OWLVID" "Lang"
  ReadRegStr $1 HKCU "${UN}" "DisplayVersion"
  ${If} $0 == "en"
    StrCpy $LANGUAGE 1033
  ${ElseIf} $0 == ""
  ${AndIf} $1 == ""
    !insertmacro MUI_LANGDLL_DISPLAY
  ${EndIf}
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    ${If} $LANGUAGE == 1033
      MessageBox MB_OK|MB_ICONSTOP "OWLVID needs Windows 10 or 11, 64-bit." /SD IDOK
    ${Else}
      MessageBox MB_OK|MB_ICONSTOP|MB_RTLREADING|MB_RIGHT "البرنامج محتاج ويندوز 10 أو 11 بنظام 64 بت." /SD IDOK
    ${EndIf}
    Abort
  ${EndIf}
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
      ${If} $LANGUAGE == 1033
        MessageBox MB_OK|MB_ICONEXCLAMATION "OWLVID is still open. Close it and try again." /SD IDOK
      ${Else}
        MessageBox MB_OK|MB_ICONEXCLAMATION|MB_RTLREADING|MB_RIGHT "البرنامج لسه مفتوح. اقفله وجرّب تاني." /SD IDOK
      ${EndIf}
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
  ${If} $LANGUAGE == 1033
    WriteRegStr HKCU "Software\OWLVID" "Lang" "en"
  ${Else}
    WriteRegStr HKCU "Software\OWLVID" "Lang" "ar"
  ${EndIf}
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
  StrCpy $LANGUAGE 1025
  ReadRegStr $0 HKCU "Software\OWLVID" "Lang"
  ${If} $0 == "en"
    StrCpy $LANGUAGE 1033
  ${EndIf}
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
  DeleteRegValue HKCU "Software\OWLVID" "Lang"
  DeleteRegKey /ifempty HKCU "Software\OWLVID"
  ${If} $LANGUAGE == 1033
    MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2 "Delete your playlists and saved places too?$\r$\nYour videos themselves are kept." /SD IDNO IDYES wipe IDNO keep
  ${Else}
    MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2|MB_RTLREADING|MB_RIGHT "‏أمسح كمان قوايم التشغيل وأماكن المشاهدة المحفوظة؟‏$\r$\n‏فيديوهاتك نفسها مش هتتمسح.‏" /SD IDNO IDYES wipe IDNO keep
  ${EndIf}
  wipe:
  Delete "$APPDATA\OWLVID\owlvid.json*"
  RMDir "$APPDATA\OWLVID"
  keep:
SectionEnd
