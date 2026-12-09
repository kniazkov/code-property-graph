#include <sstream>

int main() {
    std::ostringstream os("abcdef");
    std::ostream& r = os.seekp(1, std::ios_base::beg);
    return (&r == &os) ? 0 : 1;
}
