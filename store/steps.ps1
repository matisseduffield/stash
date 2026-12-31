# What only this app has, for try.ps1. $theirs is the folder of the copy from GitHub, and $own the one that belongs to the package.
$keeps = $true

function First {
    Letters 'made up for this test{ENTER}'
    Letters 'made up for this test{ENTER}'
    Start-Sleep 4
    Photo '1 after choosing a password'
    Check 'a master password can be chosen' (Test-Path "$theirs\vault.dat")
}

function Before { }

function OpenSettings {
    if (-not (Press 'Import')) {
        Letters 'made up for this test{ENTER}'
        Start-Sleep 4
        Photo '2 unlocked'
        Check 'opens with what was kept after it was removed, and the settings' (Press 'Import')
    }
}

function Change { }

function After { Check 'the passwords are still there' (Test-Path "$theirs\vault.dat") }
