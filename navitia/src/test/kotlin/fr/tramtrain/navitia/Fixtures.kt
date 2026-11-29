package fr.tramtrain.navitia

internal fun fixture(name: String): String =
    requireNotNull(object {}.javaClass.classLoader.getResource(name)) { "fixture $name" }.readText()
