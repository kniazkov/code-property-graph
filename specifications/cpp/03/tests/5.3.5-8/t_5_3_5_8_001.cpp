int main() {
    int* pointer = ::new int;
    ::delete pointer;
    return 0;
}
