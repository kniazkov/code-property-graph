#include <cassert>
#include <functional>
#include <map>

int main() {
    std::map<int, int, std::less<int> > m;
    m[1] = 2;
    assert(m.size() == 1);
    return 0;
}
