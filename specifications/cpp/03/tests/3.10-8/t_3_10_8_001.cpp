#include <cassert>

int main() {
    int value = 1;
    const int& ref = value;
    assert(ref == 1);
    return 0;
}
