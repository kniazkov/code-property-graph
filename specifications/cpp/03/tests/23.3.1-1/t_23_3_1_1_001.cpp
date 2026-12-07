#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    m[1] = 10;
    m[1] = 20;
    assert(m.size() == 1);
    assert(m[1] == 20);
    return 0;
}
