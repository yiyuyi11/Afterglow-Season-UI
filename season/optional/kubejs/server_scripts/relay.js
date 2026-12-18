// Optional tech-server engineering recipe. The vanilla recipe remains available.
// Completion is still checked on the server by the season bridge.
ServerEvents.recipes(event => {
  event.shaped('minecraft:repeater', [' T ', 'TRT', 'CCC'], {
    T: 'minecraft:redstone_torch',
    R: 'minecraft:redstone',
    C: 'minecraft:cut_copper'
  }).id('season_protocol:copper_relay')
})
