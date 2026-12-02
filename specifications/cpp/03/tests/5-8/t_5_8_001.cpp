#include <cassert>

int main() {
    int value = 3;
    int copy = value;
    assert(copy == 3);
    int data[2] = {1, 2};
    int* pointer = data;
    assert(*pointer == 1);
    return 0;
}
