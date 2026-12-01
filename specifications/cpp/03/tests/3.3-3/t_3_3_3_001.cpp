#include <cassert>

int main() {
    int outer = 1;
    {
        int inner = 2;
        assert(inner == 2);
    }
    assert(outer == 1);
    return 0;
}
