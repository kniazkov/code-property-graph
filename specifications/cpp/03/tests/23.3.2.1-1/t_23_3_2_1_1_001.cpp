#include <cassert>
#include <map>

int main() {
    std::multimap<int, int> m;
    assert(m.empty());
    return 0;
}
