#include <sstream>

int main() {
    std::ostringstream os;
    bool a = !os;
    os.setstate(std::ios_base::failbit);
    bool b = !os;
    return (!a && b) ? 0 : 1;
}
