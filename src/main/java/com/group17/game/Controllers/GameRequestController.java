    // Matching RAWG titles, shown as the player types on the request form.
    @GetMapping("/suggestions")
    @ResponseBody
    public List<String> suggestions(
            @RequestParam(name = "q", defaultValue = "") String query,
            @CurrentUser User user) {
        return rawgService.suggestNames(query);
    }
