#include <cassert>

int main() {
    int value = 5;
    int& alias = value;
    assert(alias == 5);
    int data[2] = {1, 2};
    assert(data[1] == 2);
    return 0;
}
