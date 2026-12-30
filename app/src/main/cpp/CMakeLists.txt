cmake_minimum_required(VERSION 3.22.1)
project(vortex_layers C CXX)

# 16 capas (nivel 1..4 x nitido 0/1 x escalonado 0/1). El nombre del .so codifica la config,
# asi el juego recibe la configuracion sin IPC, sin archivos y sin leer propiedades (SELinux-proof).
foreach(LEVEL 1 2 3 4)
  foreach(SHARP 0 1)
    foreach(STEPPED 0 1)
      set(TGT VkLayer_vortex_l${LEVEL}_s${SHARP}_d${STEPPED})
      add_library(${TGT} SHARED vortex_texture_layer.cpp)
      target_compile_definitions(${TGT} PRIVATE
        VORTEX_LEVEL=${LEVEL} VORTEX_SHARP=${SHARP} VORTEX_STEPPED=${STEPPED}
        VORTEX_VK_LAYER_NAME="VK_LAYER_VORTEX_l${LEVEL}_s${SHARP}_d${STEPPED}")
      target_compile_options(${TGT} PRIVATE -Oz -fno-exceptions -fno-rtti -fvisibility=hidden -ffunction-sections -fdata-sections)
      target_link_options(${TGT} PRIVATE -Wl,--gc-sections -s -Wl,-z,max-page-size=16384)
      target_link_libraries(${TGT} log)
    endforeach()
  endforeach()
endforeach()
