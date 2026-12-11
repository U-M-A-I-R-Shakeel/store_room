package com.umair.storeroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.umair.storeroom.data.Item
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StoreRoomDatabase

/**
 * A plain list of every item in the database. Its only job for now is to
 * prove that the data layer works on a device: on first start it loads the
 * generated sample items, then shows what the items table holds.
 */
class ItemListActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = StoreRoomDatabase.get(this)
        setContent {
            LaunchedEffect(Unit) {
                SampleItems.loadIfEmpty(db, { assets.open(SampleItems.ASSET) })
            }
            val items by db.items().observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
            MaterialTheme { ItemListScreen(items) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemListScreen(items: List<Item>) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Store room items (${items.size})") }) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(items, key = { it.code }) { item ->
                ItemRow(item)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ItemRow(item: Item) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${item.code} · ${item.category}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("${item.expectedQuantity} ${item.unit}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemListPreview() {
    MaterialTheme {
        ItemListScreen(
            listOf(
                Item("ART-001", "Poster paint 500 ml red", "Art", "bottle", 9, 0),
                Item("STA-001", "A4 copy paper 80 gsm", "Stationery", "ream", 27, 0),
            ),
        )
    }
}
