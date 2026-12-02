int main() {
    char c = 'a';
    char* p = &c;
    char** pp = &p;
    const char** q = pp;
    return 0;
}
