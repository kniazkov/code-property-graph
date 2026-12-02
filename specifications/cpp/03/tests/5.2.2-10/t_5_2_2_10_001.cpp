#include <cassert>

int& reference(int& value) {
    return value;
}

int main() {
    int number = 1;
    reference(number) = 2;
    assert(number == 2);
    return 0;
}
