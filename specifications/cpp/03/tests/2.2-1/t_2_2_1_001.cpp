int main() {
    const char* text = "abcXYZ019_{}[]#()<>%:;.?*+-/&|!=";
    return text[0] == 'a' ? 0 : 1;
}
