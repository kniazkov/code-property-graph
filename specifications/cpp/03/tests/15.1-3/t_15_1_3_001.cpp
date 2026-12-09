int main() {
    int data[3] = {1, 2, 3};
    int* got = 0;
    try { throw data; }
    catch (int* p) { got = p; }
    return (got == data) ? 0 : 1;
}
