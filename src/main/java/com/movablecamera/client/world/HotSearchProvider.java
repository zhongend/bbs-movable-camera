package com.movablecamera.client.world;

import net.minecraft.client.search.ReloadableSearchProvider;
import net.minecraft.client.search.SearchManager;

import java.util.List;

/** Keep login's recipes and tags intact, but avoid indexing all their translated tooltips
 * while the client is waiting for its position. Each sync installs a fresh provider. */
public final class HotSearchProvider<T> implements ReloadableSearchProvider<T>
{
    private final SearchManager.ProviderGetter<T> factory;
    private final List<T> values;
    private ReloadableSearchProvider<T> index;

    public HotSearchProvider(SearchManager.ProviderGetter<T> factory, List<T> values)
    {
        this.factory = factory;
        this.values = List.copyOf(values);
    }

    @Override
    public synchronized List<T> findAll(String query)
    {
        if (this.index == null)
        {
            var created = this.factory.apply(this.values);
            created.reload();
            this.index = created;
        }
        return this.index.findAll(query);
    }

    @Override
    public synchronized void reload()
    {
        // Resource/language reloads must invalidate even an already materialized index.
        this.index = null;
    }
}
