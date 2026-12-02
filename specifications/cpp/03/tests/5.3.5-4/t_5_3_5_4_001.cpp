int main() {
    int* pointer = new int;
    delete pointer;
    pointer = 0;
    return 0;
}
