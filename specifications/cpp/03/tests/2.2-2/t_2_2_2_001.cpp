int main() {
    const char* text = "\u00E9";
    return text[0] != 0 ? 0 : 1;
}
