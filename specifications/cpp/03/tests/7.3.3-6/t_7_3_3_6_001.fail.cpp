struct X { int i; };

void f() {
    using X::i;
}

int main() {
    return 0;
}
