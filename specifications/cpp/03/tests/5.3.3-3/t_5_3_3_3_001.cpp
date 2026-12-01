int f() { return 0; }

int main() {
    return sizeof(&f) == sizeof(int (*)()) ? 0 : 1;
}
