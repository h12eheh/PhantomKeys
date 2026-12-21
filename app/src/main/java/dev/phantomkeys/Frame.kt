package dev.phantomkeys


data class Point(val x: Float, val y: Float, val z: Float)
data class Hand(val points: List<Point>, val label: String, val score: Float)
data class Frame(val ms: Long, val width: Int, val height: Int, val hands: List<Hand>,
                 val inferenceMs: Float, val thermal: Int, val sensorNs: Long, val rotation: Int)
