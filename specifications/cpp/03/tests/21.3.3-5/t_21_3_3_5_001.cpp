#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    s.resize(5, 'x');
    assert(s.size() == 5);
    return 0;
}
