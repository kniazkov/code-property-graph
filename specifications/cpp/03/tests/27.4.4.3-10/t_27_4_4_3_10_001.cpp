#include <sstream>

int main() {
    std::ostringstream a;
    std::ostringstream b;
    b.setstate(std::ios_base::badbit);
    return (!a.bad() && b.bad()) ? 0 : 1;
}
