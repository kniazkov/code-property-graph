#include <cassert>

int x = 1;

int main() {
    int x = 2;
    {
        int x = 3;
        assert(x == 3);
    }
    assert(x == 2);
    return 0;
}
