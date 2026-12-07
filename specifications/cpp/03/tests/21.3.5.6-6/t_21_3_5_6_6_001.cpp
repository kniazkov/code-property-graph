#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    std::string t("xxXYyy");
    std::string& r = s.replace(1, 2, t, 2, 2);
    assert(&r == &s);
    assert(s == "aXYdef");
    return 0;
}
