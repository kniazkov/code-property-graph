#include <cassert>

struct Counter {
    static int total;
};

int Counter::total = 0;

int main() {
    Counter::total = 3;
    assert(Counter::total == 3);
    return 0;
}
