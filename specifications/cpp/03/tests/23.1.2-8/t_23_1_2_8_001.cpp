#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    m[1] = 10;
    m[3] = 30;
    std::map<int, int>::iterator it = m.find(3);
    m[2] = 20;
    assert(it->second == 30);
    return 0;
}
