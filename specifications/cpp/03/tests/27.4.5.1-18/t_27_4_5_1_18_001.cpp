#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ios_base& r = std::skipws(os);
    return (&r == static_cast<std::ios_base*>(&os)) ? 0 : 1;
}
