#include <cassert>

int destroyed = 0;

struct Guard {
    ~Guard() { ++destroyed; }
};

int main() {
    {
        Guard g;
        (void)g;
    }
    assert(destroyed == 1);
    return 0;
}
