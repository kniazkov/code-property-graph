#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.append(3, 'x');
    assert(s == "abxxx");
    return 0;
}
