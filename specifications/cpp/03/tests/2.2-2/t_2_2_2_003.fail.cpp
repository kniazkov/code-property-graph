int main() {
    const char* text = "\u001F";
    return text[0] != 0 ? 0 : 1;
}
