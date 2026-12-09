#include <sstream>

int main() {
    std::ostringstream os;
    os.put('a');
    os.write("bc", 2);
    return (os.str() == "abc") ? 0 : 1;
}
