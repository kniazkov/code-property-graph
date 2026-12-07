#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.rfind('b') == 4);
    return 0;
}
