int main() {
    int count = 3;
    int* pointer = new int[count];
    delete[] pointer;
    return 0;
}
