struct X {
    int value;
};

int main() {
    const int X::* p = &X::value;
    int X::* q = p;
    return 0;
}
