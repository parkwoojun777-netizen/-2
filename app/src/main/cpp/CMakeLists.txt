cmake_minimum_required(VERSION 3.22.1)

if (DEFINED APPLICATION_ID)
    add_compile_definitions(APPLICATION_ID="${APPLICATION_ID}")
endif()

add_subdirectory(winlator)
add_subdirectory(vortekrenderer)
add_subdirectory(virglrenderer)
add_subdirectory(midihandler)
add_subdirectory(libadrenotools)
add_subdirectory(gladiorenderer)