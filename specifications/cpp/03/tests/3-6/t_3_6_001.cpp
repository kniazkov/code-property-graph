struct S {
    int value;
};

int main() {
    S object;
    object.value = 1;
    return object.value == 1 ? 0 : 1;
}
