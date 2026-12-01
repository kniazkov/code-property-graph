#include <cassert>

int main() {
    int value = 1;
    {
        int value = 2;
        assert(value == 2);
    }
    assert(value == 1);
    return 0;
}
