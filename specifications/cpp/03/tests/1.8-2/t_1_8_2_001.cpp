#include <cassert>

struct Pair {
    int first;
    int second;
};

int main() {
    Pair pair = {1, 2};
    assert(&pair.first != &pair.second);
    assert(sizeof(pair) >= sizeof(int) * 2);
    return 0;
}
