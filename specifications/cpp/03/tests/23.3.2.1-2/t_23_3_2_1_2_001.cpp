#include <cassert>
#include <map>

int main() {
    std::multimap<int, int> m;
    assert(m.size() == 0);
    return 0;
}
