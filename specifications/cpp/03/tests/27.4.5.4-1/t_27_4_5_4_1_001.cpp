#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::fixed(os);
    return ((os.flags() & std::ios_base::floatfield) == std::ios_base::fixed) ? 0 : 1;
}
