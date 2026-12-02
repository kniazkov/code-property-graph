typedef int Number;

int main() {
    Number value = 1;
    value.~Number();
    Number* pointer = &value;
    pointer->~Number();
    return 0;
}
