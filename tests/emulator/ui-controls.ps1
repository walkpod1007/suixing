# Test replay and phone view exclusively in the isolated emulator.
function Get-ToolTree {
  for($attempt=0;$attempt -lt 3;$attempt++){
    $xml=(Invoke-AvdCommand @('exec-out','uiautomator','dump','/dev/tty')) -join ''
    $match=[regex]::Match($xml,'(?s)<hierarchy.+?</hierarchy>')
    if($match.Success){return [xml]$match.Value}
    Start-Sleep -Milliseconds 360
  }
  throw ('Missing AVD view tree: '+$xml.Substring(0,[Math]::Min(120,$xml.Length)))
}
function Press-ToolButton([string]$Label,[int]$Scroll=0){
  for($row=0;$row -le $Scroll;$row++){
    $tree=Get-ToolTree
    $node=$tree.SelectSingleNode("//node[@package='$package' and @text='$Label' and @clickable='true' and @enabled='true']")
    if($node){break}
    if($row -lt $Scroll){Invoke-AvdCommand @('shell','input','swipe','712','1820','708','968','360')|Out-Null;Start-Sleep -Milliseconds 420}
  }
  if(!$node){throw "Not visible: $Label"}
  $bounds=[regex]::Matches($node.bounds,'\d+')
  $x=[math]::Floor(([int]$bounds[0].Value+[int]$bounds[2].Value)/2)
  $y=[math]::Floor(([int]$bounds[1].Value+[int]$bounds[3].Value)/2)
  Invoke-AvdCommand @('shell','input','tap',"$x","$y")|Out-Null
  Start-Sleep -Milliseconds 450
}
function Start-ToolUI([string]$Type) {
  Invoke-AvdCommand @('shell','am','start','-W','-a',"fixture.$Type",'-n',"$package/.MainActivity")|Out-Null
  Start-Sleep -Milliseconds 600
}
