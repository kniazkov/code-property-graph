struct S {
    int x;
};

int main() {
    const S s = { 1 };
    s.x = 2;
    return 0;
}
