package claude

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestBaseURLWithV1(t *testing.T) {
	for in, want := range map[string]string{
		"https://freemodel.in/v1":          "https://freemodel.in",
		"https://freemodel.in/v1/":         "https://freemodel.in",
		"https://freemodel.in/v1/messages": "https://freemodel.in",
		"https://freemodel.in":             "https://freemodel.in",
		"https://openrouter.ai/api/v1":     "https://openrouter.ai/api",
		"https://example.com/anthropic":    "https://example.com/anthropic",
	} {
		p := Provider{BaseURL: in}
		if err := normalizeProvider(&p); err != nil || p.BaseURL != want {
			t.Errorf("%q: got %q, %v; want %q", in, p.BaseURL, err, want)
		}
	}
}

func TestModelsListWithoutModelsURL(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/v1/models" {
			http.NotFound(w, r)
			return
		}
		w.Write([]byte(`{"data":[{"id":"claude-haiku-5.5"}]}`))
	}))
	defer srv.Close()
	models, _, err := fetchProviderModelsRaw(context.Background(), Provider{BaseURL: srv.URL + "/v1", APIKey: "k"}, false)
	if err != nil || len(models) != 1 || models[0].ID != "claude-haiku-5.5" {
		t.Fatalf("got %v, %v", models, err)
	}
}
