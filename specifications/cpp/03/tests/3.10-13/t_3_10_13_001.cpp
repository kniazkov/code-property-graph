#include <cassert>

struct Cache {
    mutable int hits;
};

int main() {
    const Cache c = { 0 };
    c.hits = 1;
    assert(c.hits == 1);
    return 0;
}
