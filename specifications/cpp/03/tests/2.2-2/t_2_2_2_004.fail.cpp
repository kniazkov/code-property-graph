int main() {
    const char* text = "\u007F";
    return text[0] != 0 ? 0 : 1;
}
