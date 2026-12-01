int function() { return 1; }

int main() {
    int value = 1;
    (void)sizeof(value);
    return function() == 1 ? 0 : 1;
}
