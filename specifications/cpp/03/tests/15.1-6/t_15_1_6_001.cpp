#include <exception>
int main() {
    bool uncaught = true;
    try { throw 1; }
    catch (int) { uncaught = std::uncaught_exception(); }
    return uncaught ? 1 : 0;
}
