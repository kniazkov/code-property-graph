#include <cassert>

int main() {
    int value = 1;
    int& ref = value;
    assert(ref == 1);
    return 0;
}
